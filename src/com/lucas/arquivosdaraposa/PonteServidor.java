package com.lucas.arquivosdaraposa;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Ponte com a Ahri — o servidorzinho HTTP da portinha local.
 *
 * Só existe enquanto a sessão da ponte está ligada (digital + prazo).
 * Escuta na porta 8765 em todas as interfaces, mas só atende origem
 * loopback ou das faixas Tailscale (100.64.0.0/10 e o IPv6
 * fd7a:115c:a1e0::/48) — ver origemPermitida.
 * Leitura: /ping, /escopo e /lista. Escrita: POST /proposta guarda
 * uma proposta pra aba Revisar (quarentena só anda com o sim do
 * Lucas) e GET /proposta conta como ela terminou. v0.7: POST /mover
 * move/renomeia direto, sem revisão — mas só com a chavinha dos
 * Ajustes ligada pelo Lucas com digital (desligada = 403). Não
 * existe endpoint de apagar, e quarentena no /mover recusa o lote.
 * Nenhum pedido malformado derruba o app — cada conexão tem seu
 * try/catch e timeout.
 */
public class PonteServidor {

    public static final int PORTA = 8765;
    private static final int LIMITE_CABECALHO = 16 * 1024;
    private static final int LIMITE_CORPO = 64 * 1024;
    private static final int LIMITE_ITENS = 2000;

    /** O que o servidor precisa saber do app, sem conhecer a tela. */
    public interface Fonte {
        File raiz();
        Set<String> escopo();
        String codigoPareamento();
        long sessaoRestanteSeg();
        String versao();
        /** Guarda a proposta aguardando. False se já houver uma. */
        boolean guardarPropostaPendente(PonteProposta.Proposta proposta);
        /** A última proposta (aguardando ou decidida), ou null. */
        PonteProposta.Proposta estadoProposta();
        /** Avisa a tela que chegou proposta (selo/toast). */
        void propostaChegou();
        /** A chavinha "mover/renomear sem revisão" está ligada? */
        boolean moverDiretoLigado();
        /** Executa o lote direto já validado e registra no histórico. */
        PonteProposta.Resultado executarMoverDireto(
                PonteProposta.Proposta lote);
    }

    private final Fonte fonte;
    private final PonteProtocolo.AntiReplay antiReplay =
            new PonteProtocolo.AntiReplay();
    private volatile ServerSocket servidor;
    private volatile boolean rodando = false;
    private volatile boolean tailscaleDetectado = false;
    // Diagnóstico da última visita (só em memória): pra UI mostrar
    // "Última visita: HH:MM · aceita/recusada" e nunca depurar no escuro.
    // Última ação direta (só em memória), pro /ping contar.
    private volatile String ultimaAcaoTitulo = null;
    private volatile int ultimaAcaoFeitos = 0;
    private volatile long ultimaAcaoQuando = 0;
    private volatile long ultimaVisitaMs = 0;
    private volatile String ultimaOrigem = null;
    private volatile boolean ultimaAceita = false;

    public PonteServidor(Fonte fonte) {
        this.fonte = fonte;
    }

    public boolean tailscaleDetectado() {
        return tailscaleDetectado;
    }

    public long ultimaVisitaMs() { return ultimaVisitaMs; }
    public String ultimaOrigem() { return ultimaOrigem; }
    public boolean ultimaAceita() { return ultimaAceita; }

    /** Sobe o servidor. Chamar fora da thread da tela. */
    public synchronized void iniciar() throws IOException {
        if (rodando) return;
        // Detecção segue como diagnóstico pra UI.
        tailscaleDetectado = enderecoTailscale() != null;
        servidor = abrirSocket();
        rodando = true;
        Thread aceitadora = new Thread(new Runnable() {
            @Override public void run() { aceitarConexoes(); }
        }, "ponte-aceita");
        aceitadora.setDaemon(true);
        aceitadora.start();
    }

    private static ServerSocket abrirSocket() throws IOException {
        ServerSocket socket = new ServerSocket();
        socket.setReuseAddress(true);
        // Bind wildcard dual-stack (inclui 127.0.0.1 e ::1): no Android
        // o Tailscale roda em userspace e entrega as conexões de entrada
        // da tailnet via localhost, não no endereço do tun — preso só no
        // IP 100.x, o socket nunca recebia (teste real da v0.5). Quem
        // protege é o filtro de origem em aceitarConexoes + o HMAC.
        socket.bind(new InetSocketAddress(PORTA));
        return socket;
    }

    public synchronized void parar() {
        rodando = false;
        ServerSocket socket = servidor;
        servidor = null;
        if (socket != null) {
            try { socket.close(); } catch (IOException ignorado) { }
        }
    }

    /** O IPv4 do Tailscale neste aparelho (100.64.0.0/10), ou null. */
    static InetAddress enderecoTailscale() {
        try {
            Enumeration<NetworkInterface> interfaces =
                    NetworkInterface.getNetworkInterfaces();
            while (interfaces.hasMoreElements()) {
                NetworkInterface ni = interfaces.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                Enumeration<InetAddress> enderecos = ni.getInetAddresses();
                while (enderecos.hasMoreElements()) {
                    InetAddress e = enderecos.nextElement();
                    if (e instanceof Inet4Address && ehTailscale(e)) return e;
                }
            }
        } catch (Exception ignorado) {
            // Sem rede legível: quem chama decide o plano B.
        }
        return null;
    }

    static boolean ehTailscale(InetAddress endereco) {
        byte[] b = endereco.getAddress();
        if (b.length != 4) return false;
        int primeiro = b[0] & 0xff;
        int segundo = b[1] & 0xff;
        return primeiro == 100 && segundo >= 64 && segundo <= 127;
    }

    /**
     * Filtro de origem: só loopback (é por onde o Tailscale do Android
     * entrega a entrada da tailnet) ou endereço da faixa Tailscale.
     * Qualquer outra origem — ex.: alguém no Wi-Fi da casa — é fechada
     * sem resposta nenhuma.
     */
    public static boolean origemPermitida(InetAddress remoto) {
        if (remoto == null) return false;
        if (remoto.isLoopbackAddress()) return true;
        byte[] b = remoto.getAddress();
        // IPv4 mapeado em IPv6 (::ffff:a.b.c.d): olha os 4 bytes finais.
        if (b.length == 16) {
            boolean mapeado = true;
            for (int i = 0; i < 10; i++) if (b[i] != 0) mapeado = false;
            if (mapeado && (b[10] & 0xff) == 0xff && (b[11] & 0xff) == 0xff) {
                int primeiro = b[12] & 0xff;
                int segundo = b[13] & 0xff;
                if (primeiro == 127) return true;
                return primeiro == 100 && segundo >= 64 && segundo <= 127;
            }
            // IPv6 da tailnet: fd7a:115c:a1e0::/48 (v0.5.2 — o tráfego
            // pode chegar com o endereço IPv6 do nó, não o 100.x).
            return (b[0] & 0xff) == 0xfd && (b[1] & 0xff) == 0x7a
                    && (b[2] & 0xff) == 0x11 && (b[3] & 0xff) == 0x5c
                    && (b[4] & 0xff) == 0xa1 && (b[5] & 0xff) == 0xe0;
        }
        return ehTailscale(remoto);
    }

    /**
     * Loop de aceitar RESILIENTE (v0.6.1): um IOException transitório
     * no accept não mata mais o servidor em silêncio (era uma das
     * hipóteses dos chamados pararem de alcançar o app com o cartão
     * dizendo "ligada"). Erro com o socket vivo: espera 500ms e
     * continua. Socket fechado com a sessão ativa: tenta reabrir o
     * bind até 3 vezes. Só o parar() encerra de verdade.
     */
    private void aceitarConexoes() {
        int tentativasReabrir = 0;
        while (rodando) {
            final Socket conexao;
            try {
                conexao = servidor.accept();
                tentativasReabrir = 0;
            } catch (IOException e) {
                if (!rodando) break; // parar() chamou: encerra limpo
                ServerSocket atual = servidor;
                if (atual == null || atual.isClosed()) {
                    if (tentativasReabrir >= 3) {
                        rodando = false; // desistiu: estado honesto
                        break;
                    }
                    tentativasReabrir++;
                    dormir(500);
                    if (!rodando) break;
                    try {
                        servidor = abrirSocket();
                    } catch (IOException naoAbriu) {
                        // tenta de novo na próxima volta, até o limite
                    }
                } else {
                    dormir(500); // tropeço transitório: respira e segue
                }
                continue;
            }
            boolean aceita = origemPermitida(conexao.getInetAddress());
            ultimaVisitaMs = System.currentTimeMillis();
            ultimaOrigem = conexao.getInetAddress() != null
                    ? conexao.getInetAddress().getHostAddress() : "?";
            ultimaAceita = aceita;
            if (!aceita) {
                try { conexao.close(); } catch (IOException ignorado) { }
                continue;
            }
            Thread t = new Thread(new Runnable() {
                @Override public void run() { atender(conexao); }
            }, "ponte-conexao");
            t.setDaemon(true);
            t.start();
        }
    }

    private static void dormir(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignorado) {
            Thread.currentThread().interrupt();
        }
    }

    private void atender(Socket conexao) {
        try {
            conexao.setSoTimeout(10000);
            Pedido pedido = lerPedido(conexao.getInputStream());
            if (pedido == null) {
                responder(conexao, 400, "{\"ok\":false,\"erro\":\"pedido inválido\"}");
                return;
            }
            if (pedido.corpoGrande) {
                responder(conexao, 413, "{\"ok\":false,\"erro\":\"corpo grande demais\"}");
                return;
            }
            if (!autenticado(pedido)) {
                responder(conexao, 401, "{\"ok\":false,\"erro\":\"não autorizado\"}");
                return;
            }
            String caminho = pedido.caminho();
            if ("/proposta".equals(caminho) && "POST".equals(pedido.metodo)) {
                responderPostProposta(conexao, pedido.corpo);
            } else if ("/mover".equals(caminho)
                    && "POST".equals(pedido.metodo)) {
                responderPostMover(conexao, pedido.corpo);
            } else if (!"GET".equals(pedido.metodo)) {
                responder(conexao, 405, "{\"ok\":false,\"erro\":\"método não permitido\"}");
            } else if ("/ping".equals(caminho)) {
                responder(conexao, 200, jsonPing());
            } else if ("/escopo".equals(caminho)) {
                responder(conexao, 200, "{\"ok\":true,\"escopo\":"
                        + jsonEscopo() + "}");
            } else if ("/lista".equals(caminho)) {
                responderLista(conexao, pedido.parametro("pasta"));
            } else if ("/proposta".equals(caminho)) {
                responder(conexao, 200,
                        PonteProposta.estadoJson(fonte.estadoProposta()));
            } else {
                responder(conexao, 404, "{\"ok\":false,\"erro\":\"não encontrado\"}");
            }
        } catch (Exception ignorado) {
            // Pedido malformado ou conexão caída: fecha e segue a vida.
            try {
                responder(conexao, 400, "{\"ok\":false,\"erro\":\"pedido inválido\"}");
            } catch (Exception tambemIgnorado) { }
        } finally {
            try { conexao.close(); } catch (IOException ignorado) { }
        }
    }

    private boolean autenticado(Pedido pedido) {
        String tsTexto = pedido.cabecalhos.get("x-raposa-timestamp");
        String nonce = pedido.cabecalhos.get("x-raposa-nonce");
        String assinatura = pedido.cabecalhos.get("x-raposa-assinatura");
        if (tsTexto == null || nonce == null || assinatura == null) return false;
        long timestamp;
        try {
            timestamp = Long.parseLong(tsTexto.trim());
        } catch (NumberFormatException e) {
            return false;
        }
        long agora = System.currentTimeMillis() / 1000L;
        boolean valida = PonteProtocolo.assinaturaValida(
                fonte.codigoPareamento(), pedido.metodo, pedido.caminhoComQuery,
                timestamp, nonce, pedido.corpo, assinatura, agora);
        // Só queima o nonce depois da assinatura conferir.
        return valida && antiReplay.registrarSeNovo(nonce);
    }

    private String jsonPing() {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"ok\":true,\"app\":\"Arquivos da Raposa\",\"versao\":")
                .append(PonteProtocolo.jsonTexto(fonte.versao()))
                .append(",\"escopo\":").append(jsonEscopo())
                .append(",\"sessaoRestanteSeg\":")
                .append(Math.max(0, fonte.sessaoRestanteSeg()))
                .append(",\"moverDireto\":").append(fonte.moverDiretoLigado())
                .append(",\"ultimaAcaoDireta\":");
        if (ultimaAcaoTitulo == null) {
            sb.append("null");
        } else {
            sb.append("{\"titulo\":")
                    .append(PonteProtocolo.jsonTexto(ultimaAcaoTitulo))
                    .append(",\"feitos\":").append(ultimaAcaoFeitos)
                    .append(",\"quando\":").append(ultimaAcaoQuando)
                    .append('}');
        }
        return sb.append('}').toString();
    }

    private String jsonEscopo() {
        List<String> nomes = new ArrayList<String>(fonte.escopo());
        Collections.sort(nomes, String.CASE_INSENSITIVE_ORDER);
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < nomes.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(PonteProtocolo.jsonTexto(nomes.get(i)));
        }
        return sb.append(']').toString();
    }

    /**
     * POST /proposta: valida inteira ou recusa inteira (400 com os
     * problemas). Uma aguardando por vez: a segunda recebe 409 e a
     * Ahri espera o Lucas decidir. Guardar NÃO executa nada.
     */
    private void responderPostProposta(Socket conexao, String corpo)
            throws IOException {
        List<String> erros = new ArrayList<String>();
        PonteProposta.Proposta proposta = PonteProposta.analisar(
                corpo, fonte.raiz(), fonte.escopo(), erros);
        if (proposta == null) {
            StringBuilder sb = new StringBuilder(
                    "{\"ok\":false,\"erro\":\"proposta inválida\",\"problemas\":[");
            for (int i = 0; i < erros.size(); i++) {
                if (i > 0) sb.append(',');
                sb.append(PonteProtocolo.jsonTexto(erros.get(i)));
            }
            sb.append("]}");
            responder(conexao, 400, sb.toString());
            return;
        }
        if (!fonte.guardarPropostaPendente(proposta)) {
            responder(conexao, 409, "{\"ok\":false,\"erro\":"
                    + "\"já existe uma proposta aguardando o Lucas decidir\"}");
            return;
        }
        fonte.propostaChegou();
        responder(conexao, 200, "{\"ok\":true,\"estado\":\"aguardando\","
                + "\"titulo\":" + PonteProtocolo.jsonTexto(proposta.titulo)
                + ",\"total\":" + proposta.total + "}");
    }

    /**
     * POST /mover (v0.7): mover/renomear direto, sem revisão — só
     * com a chavinha dos Ajustes ligada pelo Lucas. Desligada: 403 e
     * nada acontece. Ligada: valida o lote inteiro (item inválido ou
     * quarentena recusa tudo com 400) e executa na hora.
     */
    private void responderPostMover(Socket conexao, String corpo)
            throws IOException {
        if (!fonte.moverDiretoLigado()) {
            responder(conexao, 403, "{\"ok\":false,\"erro\":"
                    + "\"mover direto desligado nos Ajustes\"}");
            return;
        }
        List<String> erros = new ArrayList<String>();
        PonteProposta.Proposta lote = PonteProposta.analisarMoverDireto(
                corpo, fonte.raiz(), fonte.escopo(), erros);
        if (lote == null) {
            StringBuilder sb = new StringBuilder(
                    "{\"ok\":false,\"erro\":\"lote inválido\",\"problemas\":[");
            for (int i = 0; i < erros.size(); i++) {
                if (i > 0) sb.append(',');
                sb.append(PonteProtocolo.jsonTexto(erros.get(i)));
            }
            sb.append("]}");
            responder(conexao, 400, sb.toString());
            return;
        }
        PonteProposta.Resultado resultado =
                fonte.executarMoverDireto(lote);
        ultimaAcaoTitulo = lote.titulo;
        ultimaAcaoFeitos = resultado.feitos;
        ultimaAcaoQuando = System.currentTimeMillis();
        StringBuilder sb = new StringBuilder();
        sb.append("{\"ok\":true,\"titulo\":")
                .append(PonteProtocolo.jsonTexto(lote.titulo))
                .append(",\"total\":").append(lote.total)
                .append(",\"feitos\":").append(resultado.feitos)
                .append(",\"falhas\":[");
        for (int i = 0; i < resultado.falhas.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(PonteProtocolo.jsonTexto(resultado.falhas.get(i)));
        }
        sb.append("]}");
        responder(conexao, 200, sb.toString());
    }

    private void responderLista(Socket conexao, String pasta) throws IOException {
        Set<String> escopo = fonte.escopo();
        if (escopo.isEmpty()) {
            responder(conexao, 403, "{\"ok\":false,\"erro\":\"escopo vazio\"}");
            return;
        }
        String relativa = pasta;
        if (relativa == null || relativa.trim().isEmpty()) {
            List<String> nomes = new ArrayList<String>(escopo);
            Collections.sort(nomes, String.CASE_INSENSITIVE_ORDER);
            relativa = nomes.get(0);
        }
        File dir = PonteProtocolo.resolverDentroDoEscopo(
                fonte.raiz(), escopo, relativa);
        if (dir == null) {
            responder(conexao, 403, "{\"ok\":false,\"erro\":\"fora do escopo\"}");
            return;
        }
        if (!dir.isDirectory()) {
            responder(conexao, 404, "{\"ok\":false,\"erro\":\"pasta não encontrada\"}");
            return;
        }
        File[] filhos = dir.listFiles();
        List<File> visiveis = new ArrayList<File>();
        if (filhos != null) {
            for (File f : filhos) {
                if (!f.getName().startsWith(".")) visiveis.add(f); // ocultos, não
            }
        }
        final Collator colator = Collator.getInstance(new Locale("pt", "BR"));
        Collections.sort(visiveis, new Comparator<File>() {
            @Override public int compare(File a, File b) {
                if (a.isDirectory() != b.isDirectory()) {
                    return a.isDirectory() ? -1 : 1; // pastas primeiro
                }
                return colator.compare(a.getName(), b.getName());
            }
        });
        boolean truncado = visiveis.size() > LIMITE_ITENS;
        if (truncado) visiveis = visiveis.subList(0, LIMITE_ITENS);

        StringBuilder sb = new StringBuilder();
        sb.append("{\"ok\":true,\"pasta\":")
                .append(PonteProtocolo.jsonTexto(relativa.trim()))
                .append(",\"truncado\":").append(truncado)
                .append(",\"itens\":[");
        for (int i = 0; i < visiveis.size(); i++) {
            File f = visiveis.get(i);
            if (i > 0) sb.append(',');
            sb.append("{\"nome\":").append(PonteProtocolo.jsonTexto(f.getName()))
                    .append(",\"pasta\":").append(f.isDirectory())
                    .append(",\"tamanho\":").append(f.isDirectory() ? 0 : f.length())
                    .append(",\"modificado\":").append(f.lastModified())
                    .append('}');
        }
        sb.append("]}");
        responder(conexao, 200, sb.toString());
    }

    // ------------------------------------------------------------ HTTP cru

    private static class Pedido {
        String metodo;
        String caminhoComQuery;
        String corpo = "";
        boolean corpoGrande = false;
        final Map<String, String> cabecalhos = new HashMap<String, String>();

        String caminho() {
            int q = caminhoComQuery.indexOf('?');
            return q < 0 ? caminhoComQuery : caminhoComQuery.substring(0, q);
        }

        String parametro(String nome) {
            int q = caminhoComQuery.indexOf('?');
            if (q < 0) return null;
            for (String par : caminhoComQuery.substring(q + 1).split("&")) {
                int igual = par.indexOf('=');
                if (igual < 0) continue;
                try {
                    String chave = URLDecoder.decode(
                            par.substring(0, igual), "UTF-8");
                    if (chave.equals(nome)) {
                        return URLDecoder.decode(par.substring(igual + 1), "UTF-8");
                    }
                } catch (Exception ignorado) {
                    return null;
                }
            }
            return null;
        }
    }

    private Pedido lerPedido(InputStream entrada) throws IOException {
        BufferedInputStream in = new BufferedInputStream(entrada);
        ByteArrayOutputStream cabecalho = new ByteArrayOutputStream();
        int ultimo = -1, penultimo = -1, antepenultimo = -1;
        while (cabecalho.size() <= LIMITE_CABECALHO) {
            int b = in.read();
            if (b < 0) return null;
            cabecalho.write(b);
            boolean fimDuplo = (antepenultimo == '\r' && penultimo == '\n'
                    && ultimo == '\r' && b == '\n')
                    || (ultimo == '\n' && b == '\n');
            antepenultimo = penultimo;
            penultimo = ultimo;
            ultimo = b;
            if (fimDuplo) break;
        }
        if (cabecalho.size() > LIMITE_CABECALHO) return null;

        String texto = new String(cabecalho.toByteArray(), StandardCharsets.UTF_8);
        String[] linhas = texto.split("\r?\n");
        if (linhas.length == 0) return null;
        String[] primeira = linhas[0].trim().split("\\s+");
        if (primeira.length < 2) return null;

        Pedido pedido = new Pedido();
        pedido.metodo = primeira[0].toUpperCase(Locale.ROOT);
        pedido.caminhoComQuery = primeira[1];
        int tamanhoCorpo = 0;
        for (int i = 1; i < linhas.length; i++) {
            int doisPontos = linhas[i].indexOf(':');
            if (doisPontos < 0) continue;
            String nome = linhas[i].substring(0, doisPontos).trim()
                    .toLowerCase(Locale.ROOT);
            String valor = linhas[i].substring(doisPontos + 1).trim();
            pedido.cabecalhos.put(nome, valor);
            if (nome.equals("content-length")) {
                try {
                    tamanhoCorpo = Integer.parseInt(valor);
                } catch (NumberFormatException e) {
                    return null;
                }
            }
        }
        if (tamanhoCorpo < 0) return null;
        if (tamanhoCorpo > LIMITE_CORPO) {
            pedido.corpoGrande = true;
            return pedido;
        }
        if (tamanhoCorpo > 0) {
            byte[] corpo = new byte[tamanhoCorpo];
            int lidos = 0;
            while (lidos < tamanhoCorpo) {
                int n = in.read(corpo, lidos, tamanhoCorpo - lidos);
                if (n < 0) return null;
                lidos += n;
            }
            pedido.corpo = new String(corpo, StandardCharsets.UTF_8);
        }
        return pedido;
    }

    private void responder(Socket conexao, int codigo, String json)
            throws IOException {
        String motivo;
        switch (codigo) {
            case 200: motivo = "OK"; break;
            case 400: motivo = "Bad Request"; break;
            case 401: motivo = "Unauthorized"; break;
            case 403: motivo = "Forbidden"; break;
            case 404: motivo = "Not Found"; break;
            case 405: motivo = "Method Not Allowed"; break;
            case 409: motivo = "Conflict"; break;
            case 413: motivo = "Payload Too Large"; break;
            default: motivo = "Erro";
        }
        byte[] corpo = json.getBytes(StandardCharsets.UTF_8);
        String cabecalho = "HTTP/1.1 " + codigo + " " + motivo + "\r\n"
                + "Content-Type: application/json; charset=utf-8\r\n"
                + "Content-Length: " + corpo.length + "\r\n"
                + "Connection: close\r\n\r\n";
        OutputStream saida = conexao.getOutputStream();
        saida.write(cabecalho.getBytes(StandardCharsets.UTF_8));
        saida.write(corpo);
        saida.flush();
    }

    // Só pra deixar claro no código quais pastas a lista enxerga.
    static final List<String> ENDPOINTS = Arrays.asList("/ping", "/escopo", "/lista", "/proposta", "/mover");
}

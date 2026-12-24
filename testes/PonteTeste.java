import com.lucas.arquivosdaraposa.Organizador;
import com.lucas.arquivosdaraposa.PonteProtocolo;
import com.lucas.arquivosdaraposa.PonteProposta;
import com.lucas.arquivosdaraposa.PonteServidor;
import com.lucas.arquivosdaraposa.Quarentena;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Testes da lógica pura da ponte (roda na JVM, fora do APK). */
public class PonteTeste {
    static int passaram = 0;

    static void confere(boolean condicao, String nome) {
        if (!condicao) throw new AssertionError("FALHOU: " + nome);
        passaram++;
        System.out.println("ok - " + nome);
    }

    /** Um pedido assinado cru pro servidor de teste, via ::1. */
    static String pedirAssinado(String metodo, String caminho, String corpo)
            throws Exception {
        long ts = System.currentTimeMillis() / 1000L;
        String nonce = Long.toHexString(System.nanoTime())
                + Long.toHexString(ts);
        String assinatura = PonteProtocolo.assinar(
                "ABCD-EFGH-JKLM-NPQR", metodo, caminho, ts, nonce, corpo);
        Socket s = new Socket("::1", PonteServidor.PORTA);
        s.setSoTimeout(5000);
        OutputStream out = s.getOutputStream();
        byte[] corpoBytes = corpo.getBytes(StandardCharsets.UTF_8);
        String cabecalho = metodo + " " + caminho + " HTTP/1.1\r\n"
                + "Host: 127.0.0.1\r\n"
                + "Content-Type: application/json; charset=utf-8\r\n"
                + "Content-Length: " + corpoBytes.length + "\r\n"
                + "X-Raposa-Timestamp: " + ts + "\r\n"
                + "X-Raposa-Nonce: " + nonce + "\r\n"
                + "X-Raposa-Assinatura: " + assinatura + "\r\n\r\n";
        out.write(cabecalho.getBytes(StandardCharsets.UTF_8));
        out.write(corpoBytes);
        out.flush();
        InputStream in = s.getInputStream();
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] pedaco = new byte[1024];
        int lidos;
        while ((lidos = in.read(pedaco)) != -1) buf.write(pedaco, 0, lidos);
        s.close();
        return new String(buf.toByteArray(), StandardCharsets.UTF_8);
    }

    public static void main(String[] args) throws Exception {
        String codigo = "ABCD-EFGH-JKLM-NPQR";
        long agora = 1766500000L;
        String nonce = "0123456789abcdef";
        String caminho = "/lista?pasta=Download";

        // Vetor fixo: o ponte.py tem que produzir a mesma assinatura.
        String assinatura = PonteProtocolo.assinar(
                codigo, "GET", caminho, agora, nonce, "");
        System.out.println("ASSINATURA=" + assinatura);
        confere(assinatura.length() == 64, "assinatura hex de 64 chars");

        confere(PonteProtocolo.assinaturaValida(codigo, "GET", caminho,
                agora, nonce, "", assinatura, agora),
                "assinatura válida no instante");
        confere(PonteProtocolo.assinaturaValida(
                "abcdefghjklmnpqr", "GET", caminho, agora, nonce, "",
                assinatura, agora),
                "código sem hífens/minúsculas normaliza igual");
        confere(!PonteProtocolo.assinaturaValida(codigo, "GET", caminho,
                agora - 301, nonce, "",
                PonteProtocolo.assinar(codigo, "GET", caminho, agora - 301,
                        nonce, ""),
                agora),
                "timestamp fora da janela de 5 min rejeita");
        confere(!PonteProtocolo.assinaturaValida(codigo, "GET", "/ping",
                agora, nonce, "", assinatura, agora),
                "assinatura de outro caminho rejeita");
        confere(!PonteProtocolo.assinaturaValida("ZZZZ-ZZZZ-ZZZZ-ZZZZ",
                "GET", caminho, agora, nonce, "", assinatura, agora),
                "código errado rejeita");

        PonteProtocolo.AntiReplay anti = new PonteProtocolo.AntiReplay();
        confere(anti.registrarSeNovo(nonce), "nonce novo aceita");
        confere(!anti.registrarSeNovo(nonce), "nonce repetido rejeita");

        // Escopo: monta uma raiz de mentira com Download e DCIM.
        File raiz = Files.createTempDirectory("ponte-teste").toFile();
        new File(raiz, "Download/PDFs").mkdirs();
        new File(raiz, "DCIM").mkdirs();
        Set<String> escopo = new HashSet<String>(Arrays.asList("Download"));
        confere(PonteProtocolo.resolverDentroDoEscopo(raiz, escopo, "Download") != null,
                "pasta autorizada resolve");
        confere(PonteProtocolo.resolverDentroDoEscopo(raiz, escopo, "Download/PDFs") != null,
                "subpasta autorizada resolve");
        confere(PonteProtocolo.resolverDentroDoEscopo(raiz, escopo, "DCIM") == null,
                "fora do escopo rejeita");
        confere(PonteProtocolo.resolverDentroDoEscopo(raiz, escopo, "Download/../DCIM") == null,
                "\"..\" escapando rejeita");
        confere(PonteProtocolo.resolverDentroDoEscopo(raiz, escopo, "../etc") == null,
                "\"..\" pra fora da raiz rejeita");
        confere(PonteProtocolo.resolverDentroDoEscopo(raiz, escopo, "/etc") == null,
                "caminho absoluto rejeita");
        confere(PonteProtocolo.resolverDentroDoEscopo(raiz, escopo, "") == null,
                "vazio rejeita (quem chama escolhe a padrão)");

        // Filtro de origem (v0.5.1): loopback e tailnet entram, resto não.
        confere(PonteServidor.origemPermitida(
                InetAddress.getByName("127.0.0.1")),
                "origem loopback aceita");
        confere(PonteServidor.origemPermitida(
                InetAddress.getByName("::1")),
                "origem ::1 aceita");
        confere(PonteServidor.origemPermitida(
                InetAddress.getByName("100.102.131.70")),
                "origem faixa Tailscale aceita");
        confere(!PonteServidor.origemPermitida(
                InetAddress.getByName("192.168.0.10")),
                "origem Wi-Fi de casa rejeita");
        confere(!PonteServidor.origemPermitida(
                InetAddress.getByName("8.8.8.8")),
                "origem internet rejeita");
        // IPv6 da tailnet (v0.5.2): fd7a:115c:a1e0::/48 entra, resto não.
        confere(PonteServidor.origemPermitida(
                InetAddress.getByName("fd7a:115c:a1e0::1")),
                "origem IPv6 tailnet aceita");
        confere(PonteServidor.origemPermitida(
                InetAddress.getByName("fd7a:115c:a1e0::b534:8347")),
                "origem IPv6 tailnet realista aceita");
        confere(!PonteServidor.origemPermitida(
                InetAddress.getByName("fd00::1")),
                "origem IPv6 local fora da tailnet rejeita");
        confere(!PonteServidor.origemPermitida(
                InetAddress.getByName("2001:db8::1")),
                "origem IPv6 internet rejeita");


        // ---- v0.6: proposta da Ahri (validação pura) ----
        Files.write(new File(raiz, "Download/x.apk").toPath(),
                "apk".getBytes(StandardCharsets.UTF_8));
        Files.write(new File(raiz, "Download/velho.zip").toPath(),
                "zip".getBytes(StandardCharsets.UTF_8));
        Files.write(new File(raiz, "DCIM/foto.jpg").toPath(),
                "jpg".getBytes(StandardCharsets.UTF_8));
        new File(raiz, Quarentena.PASTA).mkdirs();

        List<String> erros = new ArrayList<String>();
        PonteProposta.Proposta boa = PonteProposta.analisar(
                "{\"titulo\":\"Arrumar a Download\",\"itens\":["
                + "{\"acao\":\"mover\",\"de\":\"Download/x.apk\","
                + "\"para\":\"Download/APKs/x.apk\"},"
                + "{\"acao\":\"quarentena\",\"de\":\"Download/velho.zip\"}]}",
                raiz, escopo, erros);
        confere(boa != null && erros.isEmpty() && boa.total == 2
                && boa.aguardando(), "proposta válida mover+quarentena aceita");

        erros.clear();
        confere(PonteProposta.analisar(
                "{\"itens\":[{\"acao\":\"mover\",\"de\":\"DCIM/foto.jpg\","
                + "\"para\":\"Download/foto.jpg\"}]}",
                raiz, escopo, erros) == null && !erros.isEmpty(),
                "proposta com origem fora do escopo recusa inteira");
        erros.clear();
        confere(PonteProposta.analisar(
                "{\"itens\":[{\"acao\":\"quarentena\","
                + "\"de\":\"Download/nao-existe.zip\"}]}",
                raiz, escopo, erros) == null,
                "proposta com origem inexistente recusa");
        erros.clear();
        confere(PonteProposta.analisar(
                "{\"itens\":[{\"acao\":\"mover\",\"de\":\"Download/x.apk\","
                + "\"para\":\"" + Quarentena.PASTA + "/x.apk\"}]}",
                raiz, escopo, erros) == null,
                "mover pra dentro da quarentena recusa");
        erros.clear();
        confere(PonteProposta.analisar(
                "{\"itens\":[{\"acao\":\"mover\",\"de\":\"Download/x.apk\","
                + "\"para\":\"Download/.oculto/x.apk\"}]}",
                raiz, escopo, erros) == null,
                "mover pra pasta oculta recusa");
        erros.clear();
        confere(PonteProposta.analisar(
                "{\"itens\":[{\"acao\":\"apagar\","
                + "\"de\":\"Download/velho.zip\"}]}",
                raiz, escopo, erros) == null,
                "ação apagar não existe na ponte");
        erros.clear();
        confere(PonteProposta.analisar(
                "{\"itens\":[{\"acao\":\"mover\",\"de\":\"Download/x.apk\","
                + "\"para\":\"Download/x.apk\"}]}",
                raiz, escopo, erros) == null,
                "mover pra cima de si mesmo recusa");
        StringBuilder muitos = new StringBuilder("{\"itens\":[");
        for (int i = 0; i < PonteProposta.LIMITE_ITENS + 1; i++) {
            if (i > 0) muitos.append(',');
            muitos.append("{\"acao\":\"quarentena\",\"de\":\"Download/x.apk\"}");
        }
        muitos.append("]}");
        erros.clear();
        confere(PonteProposta.analisar(muitos.toString(), raiz, escopo, erros)
                == null, "proposta acima do limite de itens recusa");
        erros.clear();
        confere(PonteProposta.analisar("não é json", raiz, escopo, erros) == null,
                "JSON quebrado recusa sem crash");

        // Quarentena fora da ponte: nem com o nome no escopo ela resolve.
        Set<String> escopoComQuarentena = new HashSet<String>(
                Arrays.asList("Download", Quarentena.PASTA));
        confere(PonteProtocolo.resolverDentroDoEscopo(
                raiz, escopoComQuarentena, Quarentena.PASTA) == null,
                "/lista recusa a pasta da quarentena");

        // Persistência da proposta: ida e volta pelo arquivo interno.
        PonteProposta.Proposta voltou = PonteProposta.desserializar(
                PonteProposta.serializar(boa));
        confere(voltou != null && voltou.aguardando() && voltou.total == 2
                && voltou.itens.size() == 2
                && "Download/APKs/x.apk".equals(voltou.itens.get(0).para)
                && "quarentena".equals(voltou.itens.get(1).acao),
                "proposta aguardando sobrevive serializar/desserializar");
        voltou.estado = PonteProposta.EXECUTADA;
        voltou.feitos = 1;
        voltou.falhas.add("Download/velho.zip — sumiu");
        String estadoJson = PonteProposta.estadoJson(
                PonteProposta.desserializar(PonteProposta.serializar(voltou)));
        confere(estadoJson.contains("\"estado\":\"executada\"")
                && estadoJson.contains("\"feitos\":1")
                && estadoJson.contains("sumiu"),
                "estado executada com falhas vai pro JSON");
        confere(PonteProposta.estadoJson(null).contains("\"nenhuma\""),
                "sem proposta, estado é nenhuma");

        // Metadados da quarentena: ida e volta.
        Quarentena.Registro registro = new Quarentena.Registro();
        registro.guardado = "velho (1).zip";
        registro.original = "Download/velho.zip";
        registro.quando = 1766500000000L;
        registro.tamanho = 12345;
        List<Quarentena.Registro> registros =
                Quarentena.desserializar(Quarentena.serializar(
                        Arrays.asList(registro)));
        confere(registros.size() == 1
                && registros.get(0).guardado.equals("velho (1).zip")
                && registros.get(0).nomeOriginal().equals("velho.zip")
                && registros.get(0).pastaOriginal().equals("Download")
                && registros.get(0).tamanho == 12345,
                "metadados da quarentena ida/volta");

        // Mecânica de mover: nunca sobrescreve, colisão ganha sufixo.
        File destinoExistente = new File(raiz, "Download/APKs");
        destinoExistente.mkdirs();
        Files.write(new File(destinoExistente, "x.apk").toPath(),
                "outro".getBytes(StandardCharsets.UTF_8));
        File livre = Organizador.nomeLivre(destinoExistente, "x.apk");
        confere(livre.getName().equals("x (1).apk"),
                "colisão de destino ganha sufixo (1)");

        // ---- v0.7: mover direto (análise + execução puras) ----
        Files.write(new File(raiz, "Download/direto.txt").toPath(),
                "oi".getBytes(StandardCharsets.UTF_8));
        erros.clear();
        PonteProposta.Proposta loteBom = PonteProposta.analisarMoverDireto(
                "{\"titulo\":\"Renomear\",\"itens\":[{"
                + "\"de\":\"Download/direto.txt\","
                + "\"para\":\"Download/renomeado.txt\"}]}",
                raiz, escopo, erros);
        confere(loteBom != null && erros.isEmpty()
                && "mover".equals(loteBom.itens.get(0).acao),
                "lote direto sem acao vira mover e aceita");
        erros.clear();
        confere(PonteProposta.analisarMoverDireto(
                "{\"itens\":[{\"acao\":\"quarentena\","
                + "\"de\":\"Download/direto.txt\"}]}",
                raiz, escopo, erros) == null
                && erros.toString().contains("revisão"),
                "quarentena no lote direto recusa o lote inteiro");
        erros.clear();
        confere(PonteProposta.analisarMoverDireto(
                "{\"itens\":[{\"de\":\"DCIM/foto.jpg\","
                + "\"para\":\"Download/foto.jpg\"}]}",
                raiz, escopo, erros) == null,
                "lote direto fora do escopo recusa igual à proposta");
        File historicoPuro = new File(raiz, "historico-puro.tsv");
        PonteProposta.Resultado resultadoDireto =
                PonteProposta.executarMoverDireto(
                        loteBom, raiz, escopo, historicoPuro);
        confere(resultadoDireto.feitos == 1
                && resultadoDireto.falhas.isEmpty()
                && new File(raiz, "Download/renomeado.txt").isFile()
                && !new File(raiz, "Download/direto.txt").exists(),
                "mover direto executa na hora (renomeia)");
        String historicoTexto = new String(
                Files.readAllBytes(historicoPuro.toPath()),
                StandardCharsets.UTF_8);
        confere(historicoTexto.trim().split("\t").length == 4,
                "mover direto registra a leva no histórico (desfazer)");

        // ---- v0.9: pasta vazia (proposta revisável, nunca direto) ----
        new File(raiz, "Download/CamScanner").mkdirs();
        new File(raiz, "Download/Arvore/Filha/Neta").mkdirs();
        new File(raiz, "Download/ComArquivo").mkdirs();
        Files.write(new File(raiz, "Download/ComArquivo/x.txt").toPath(),
                "oi".getBytes(StandardCharsets.UTF_8));
        new File(raiz, "Download/ComNeto/Filha").mkdirs();
        Files.write(new File(raiz, "Download/ComNeto/Filha/y.txt").toPath(),
                "oi".getBytes(StandardCharsets.UTF_8));
        erros.clear();
        PonteProposta.Proposta propVazia = PonteProposta.analisar(
                "{\"titulo\":\"Pastas vazias\",\"itens\":["
                + "{\"acao\":\"pasta-vazia\",\"de\":\"Download/CamScanner\"},"
                + "{\"acao\":\"pasta-vazia\",\"de\":\"Download/Arvore\"}]}",
                raiz, escopo, erros);
        confere(propVazia != null && erros.isEmpty()
                && propVazia.itens.size() == 2,
                "proposta pasta-vazia aceita vazia e árvore de vazias");
        erros.clear();
        confere(PonteProposta.analisar(
                "{\"itens\":[{\"acao\":\"pasta-vazia\","
                + "\"de\":\"Download/ComArquivo\"}]}",
                raiz, escopo, erros) == null
                && erros.toString().contains("não está vazia"),
                "pasta com arquivo dentro recusa");
        erros.clear();
        confere(PonteProposta.analisar(
                "{\"itens\":[{\"acao\":\"pasta-vazia\","
                + "\"de\":\"Download/ComNeto\"}]}",
                raiz, escopo, erros) == null
                && erros.toString().contains("não está vazia"),
                "arquivo em subpasta também recusa (subárvore inteira)");
        erros.clear();
        confere(PonteProposta.analisar(
                "{\"itens\":[{\"acao\":\"pasta-vazia\",\"de\":\"Download\"}]}",
                raiz, escopo, erros) == null
                && erros.toString().contains("pasta do sistema"),
                "pasta do sistema (Download) nunca remove");
        erros.clear();
        confere(PonteProposta.analisar(
                "{\"itens\":[{\"acao\":\"pasta-vazia\","
                + "\"de\":\"Download/Arvore\"},"
                + "{\"acao\":\"pasta-vazia\","
                + "\"de\":\"Download/Arvore/Filha\"}]}",
                raiz, escopo, erros) == null,
                "pasta vazia dentro de outra da proposta recusa");
        erros.clear();
        confere(PonteProposta.analisarMoverDireto(
                "{\"itens\":[{\"acao\":\"pasta-vazia\","
                + "\"de\":\"Download/CamScanner\"}]}",
                raiz, escopo, erros) == null
                && erros.toString().contains("revisão"),
                "pasta-vazia no lote direto recusa (remoção revisa)");
        // Execução: remove a árvore vazia e o desfazer recria.
        List<File> removidas = new ArrayList<File>();
        String erroRemover = PonteProposta.removerPastaVazia(
                propVazia.itens.get(1), raiz, escopo, removidas);
        confere(erroRemover == null && removidas.size() == 3
                && !new File(raiz, "Download/Arvore").exists(),
                "execução remove pasta e subpastas vazias juntas");
        confere(PonteProposta.recriarPastas(removidas) == 3
                && new File(raiz, "Download/Arvore/Filha/Neta").isDirectory(),
                "desfazer recria a estrutura de pastas vazias");
        // Revalidação na execução: ganhou arquivo depois da proposta.
        Files.write(new File(raiz, "Download/CamScanner/novo.txt").toPath(),
                "cheguei".getBytes(StandardCharsets.UTF_8));
        List<File> removidas2 = new ArrayList<File>();
        String erroRevalidar = PonteProposta.removerPastaVazia(
                propVazia.itens.get(0), raiz, escopo, removidas2);
        confere(erroRevalidar != null && removidas2.isEmpty()
                && new File(raiz, "Download/CamScanner/novo.txt").isFile(),
                "revalidação na execução: ganhou arquivo, não apaga nada");
        // Farejador local: só as vazias de fora, nunca o topo.
        List<String> farejadas = PonteProposta.encontrarPastasVazias(
                raiz, escopo);
        confere(farejadas.contains("Download/Arvore")
                && !farejadas.contains("Download/Arvore/Filha")
                && !farejadas.contains("Download")
                && !farejadas.contains("Download/ComArquivo"),
                "farejador lista vazia de fora, sem topo nem com arquivo");

        // ---- v0.14: topo não-sistema, ocultos e escopo ----
        new File(raiz, "citra-emu").mkdirs();
        new File(raiz, "RetroArch/saves/Azahar/Azahar").mkdirs();
        new File(raiz, "RetroArch/saves/PPSSPP/PSP").mkdirs();
        Files.write(new File(raiz, "RetroArch/saves/.nomedia").toPath(),
                new byte[0]);
        Files.write(new File(raiz, "RetroArch/.gitkeep").toPath(),
                new byte[0]);
        Set<String> escopoTopo = new HashSet<String>(Arrays.asList(
                "Download", "RetroArch", "citra-emu", "DCIM"));
        erros.clear();
        PonteProposta.Proposta propTopo = PonteProposta.analisar(
                "{\"titulo\":\"Cascas\",\"itens\":["
                + "{\"acao\":\"pasta-vazia\",\"de\":\"RetroArch\"},"
                + "{\"acao\":\"pasta-vazia\",\"de\":\"citra-emu\"}]}",
                raiz, escopoTopo, erros);
        confere(propTopo != null && erros.isEmpty()
                && propTopo.itens.size() == 2,
                "topo não-sistema vazio aceita (RetroArch c/ marcador, citra-emu)");
        erros.clear();
        confere(PonteProposta.analisar(
                "{\"itens\":[{\"acao\":\"pasta-vazia\",\"de\":\"DCIM\"}]}",
                raiz, escopoTopo, erros) == null
                && erros.toString().contains("pasta do sistema"),
                "topo protegido (DCIM) recusa mesmo vazio");
        confere(PonteProposta.pastaDoSistema("download")
                && PonteProposta.pastaDoSistema("Android")
                && !PonteProposta.pastaDoSistema("RetroArch"),
                "lista de sistema sem caixa, RetroArch fora dela");
        // Oculto desconhecido bloqueia nomeado; marcador não.
        Files.write(new File(raiz,
                "RetroArch/saves/PPSSPP/PSP/.segredo").toPath(),
                "x".getBytes(StandardCharsets.UTF_8));
        erros.clear();
        confere(PonteProposta.analisar(
                "{\"itens\":[{\"acao\":\"pasta-vazia\","
                + "\"de\":\"RetroArch\"}]}",
                raiz, escopoTopo, erros) == null
                && erros.toString().contains("1 arquivo(s)")
                && erros.toString().contains(
                        "RetroArch/saves/PPSSPP/PSP/.segredo")
                && !erros.toString().contains(".nomedia"),
                "oculto desconhecido bloqueia nomeado, marcador não conta");
        new File(raiz, "RetroArch/saves/PPSSPP/PSP/.segredo").delete();
        // Farejador lista a casca de topo como um item só.
        List<String> farejadasTopo = PonteProposta.encontrarPastasVazias(
                raiz, escopoTopo);
        confere(farejadasTopo.contains("RetroArch")
                && farejadasTopo.contains("citra-emu")
                && !farejadasTopo.contains("DCIM")
                && !farejadasTopo.contains("RetroArch/saves"),
                "farejador lista casca de topo, sem sistema nem filha");
        // Execução remove topo + marcadores e tira do escopo.
        List<File> removidasTopo = new ArrayList<File>();
        String erroTopo = PonteProposta.removerPastaVazia(
                propTopo.itens.get(0), raiz, escopoTopo, removidasTopo);
        confere(erroTopo == null
                && !new File(raiz, "RetroArch").exists()
                && !escopoTopo.contains("RetroArch")
                && escopoTopo.contains("citra-emu"),
                "remover topo apaga marcadores junto e sai do escopo");
        confere(PonteProposta.recriarPastas(removidasTopo)
                        == removidasTopo.size()
                && new File(raiz, "RetroArch/saves/PPSSPP/PSP")
                        .isDirectory(),
                "desfazer recria a estrutura do topo removido");
        // Direto continua recusando pasta-vazia, mesmo de topo.
        erros.clear();
        confere(PonteProposta.analisarMoverDireto(
                "{\"itens\":[{\"acao\":\"pasta-vazia\","
                + "\"de\":\"citra-emu\"}]}",
                raiz, escopoTopo, erros) == null
                && erros.toString().contains("revisão"),
                "pasta-vazia de topo no lote direto recusa");

        // ---- v0.15: quarentena de pasta inteira ----
        // RetroArch recriada pelo desfazer acima; agora ganha a nand
        // oculta do Azahar que a ponte nem lista.
        new File(raiz, "RetroArch/saves/Azahar/Azahar/nand").mkdirs();
        Files.write(new File(raiz,
                "RetroArch/saves/Azahar/Azahar/nand/.nand-oculta").toPath(),
                "nand".getBytes(StandardCharsets.UTF_8)); // 4 bytes
        Files.write(new File(raiz, "RetroArch/visivel.txt").toPath(),
                "oi".getBytes(StandardCharsets.UTF_8)); // 2 bytes
        Set<String> escopoPasta = new HashSet<String>(Arrays.asList(
                "Download", "RetroArch", "citra-emu", "DCIM"));
        erros.clear();
        PonteProposta.Proposta propPasta = PonteProposta.analisar(
                "{\"titulo\":\"RetroArch inteira\",\"itens\":["
                + "{\"acao\":\"quarentena-pasta\",\"de\":\"RetroArch\"}]}",
                raiz, escopoPasta, erros);
        confere(propPasta != null && erros.isEmpty()
                && propPasta.itens.size() == 1,
                "quarentena-pasta aceita topo com oculto dentro");
        PonteProposta.ResumoPasta resumo = PonteProposta.resumoPasta(
                new File(raiz, "RetroArch"));
        confere(resumo.arquivos == 2 && resumo.tamanho == 6,
                "resumo conta oculto junto: 2 arquivos, 6 bytes");
        erros.clear();
        confere(PonteProposta.analisar(
                "{\"itens\":[{\"acao\":\"quarentena-pasta\","
                + "\"de\":\"DCIM\"}]}",
                raiz, escopoPasta, erros) == null
                && erros.toString().contains("pasta do sistema"),
                "quarentena-pasta de sistema (DCIM) recusa");
        erros.clear();
        confere(PonteProposta.analisar(
                "{\"itens\":[{\"acao\":\"quarentena-pasta\","
                + "\"de\":\"Download/velho.zip\"}]}",
                raiz, escopoPasta, erros) == null,
                "quarentena-pasta em arquivo recusa");
        new File(raiz, "ForaDoEscopo").mkdirs();
        erros.clear();
        confere(PonteProposta.analisar(
                "{\"itens\":[{\"acao\":\"quarentena-pasta\","
                + "\"de\":\"ForaDoEscopo\"}]}",
                raiz, escopoPasta, erros) == null
                && erros.toString().contains("fora do escopo"),
                "quarentena-pasta fora do escopo recusa");
        erros.clear();
        confere(PonteProposta.analisarMoverDireto(
                "{\"itens\":[{\"acao\":\"quarentena-pasta\","
                + "\"de\":\"RetroArch\"}]}",
                raiz, escopoPasta, erros) == null
                && erros.toString().contains("revisão"),
                "quarentena-pasta no lote direto recusa");
        erros.clear();
        confere(PonteProposta.analisar(
                "{\"itens\":[{\"acao\":\"quarentena-pasta\","
                + "\"de\":\"RetroArch\"},"
                + "{\"acao\":\"quarentena\","
                + "\"de\":\"RetroArch/visivel.txt\"}]}",
                raiz, escopoPasta, erros) == null
                && erros.toString().contains("já leva ele junto"),
                "item dentro da pasta inteira recusa na chegada");
        // Escopo: topo que sai sai do escopo; subpasta não mexe.
        confere(PonteProposta.tirarDoEscopoSeTopo(escopoPasta, "RetroArch")
                && !escopoPasta.contains("RetroArch")
                && !PonteProposta.tirarDoEscopoSeTopo(
                        escopoPasta, "Download/PDFs")
                && escopoPasta.contains("Download"),
                "topo quarentenado sai do escopo, subpasta não mexe");
        // Mover a pasta inteira pra quarentena e restaurar de volta,
        // oculto junto, sem sobrescrever.
        File dirQuarentena = new File(raiz, Quarentena.PASTA);
        dirQuarentena.mkdirs();
        File guardada = Organizador.nomeLivre(dirQuarentena, "RetroArch");
        confere(Organizador.moverPasta(new File(raiz, "RetroArch"),
                        guardada) == null
                && !new File(raiz, "RetroArch").exists()
                && new File(guardada,
                        "saves/Azahar/Azahar/nand/.nand-oculta").isFile(),
                "moverPasta leva a árvore inteira, oculto junto");
        Quarentena.Registro regPasta = new Quarentena.Registro();
        regPasta.guardado = guardada.getName();
        regPasta.original = "RetroArch";
        regPasta.quando = 123L;
        regPasta.tamanho = resumo.tamanho;
        regPasta.pasta = true;
        Quarentena.Registro regVolta = Quarentena.decodificarLinha(
                Quarentena.codificarLinha(regPasta));
        confere(regVolta != null && regVolta.pasta
                && "RetroArch".equals(regVolta.original)
                && regVolta.tamanho == 6,
                "metadado de pasta sobrevive à ida e volta do tsv");
        Quarentena.Registro regAntigo = Quarentena.decodificarLinha(
                Quarentena.codificarLinha(regPasta)
                        .replace("\tpasta", ""));
        confere(regAntigo != null && !regAntigo.pasta,
                "linha antiga de arquivo (4 campos) continua lendo");
        confere(Organizador.moverPasta(guardada,
                        new File(raiz, "RetroArch")) == null
                && new File(raiz, "RetroArch/visivel.txt").isFile(),
                "restaurar devolve a pasta inteira ao lugar");
        confere(Organizador.apagarArvore(new File(raiz, "RetroArch"))
                && !new File(raiz, "RetroArch").exists(),
                "apagarArvore apaga a árvore guardada (pós-digital)");

        // Servidor de verdade: /ping assinado via 127.0.0.1 responde 200.
        final File raizTeste = raiz;
        final Set<String> escopoTeste = escopo;
        final PonteProposta.Proposta[] pendente = new PonteProposta.Proposta[1];
        final boolean[] moverDireto = new boolean[1]; // desligado
        final File historicoTeste = new File(raiz, "historico-teste.tsv");
        PonteServidor servidor = new PonteServidor(new PonteServidor.Fonte() {
            public File raiz() { return raizTeste; }
            public Set<String> escopo() { return escopoTeste; }
            public String codigoPareamento() { return "ABCD-EFGH-JKLM-NPQR"; }
            public long sessaoRestanteSeg() { return 1800; }
            public String versao() { return "teste"; }
            public boolean guardarPropostaPendente(PonteProposta.Proposta p) {
                if (pendente[0] != null && pendente[0].aguardando()) return false;
                pendente[0] = p;
                return true;
            }
            public PonteProposta.Proposta estadoProposta() { return pendente[0]; }
            public void propostaChegou() { }
            public boolean moverDiretoLigado() { return moverDireto[0]; }
            public PonteProposta.Resultado executarMoverDireto(
                    PonteProposta.Proposta lote) {
                return PonteProposta.executarMoverDireto(
                        lote, raizTeste, escopoTeste, historicoTeste);
            }
        });
        servidor.iniciar();
        try {
            long ts = System.currentTimeMillis() / 1000L;
            String noncePing = "fedcba9876543210";
            String assPing = PonteProtocolo.assinar(
                    "ABCD-EFGH-JKLM-NPQR", "GET", "/ping", ts, noncePing, "");
            // ::1 porque a VM de build bloqueia TCP cru em IPv4 local;
            // no celular a entrega do Tailscale é via localhost (127/::1).
            Socket s = new Socket("::1", PonteServidor.PORTA);
            s.setSoTimeout(5000);
            OutputStream out = s.getOutputStream();
            out.write(("GET /ping HTTP/1.1\r\nHost: 127.0.0.1\r\n"
                    + "X-Raposa-Timestamp: " + ts + "\r\n"
                    + "X-Raposa-Nonce: " + noncePing + "\r\n"
                    + "X-Raposa-Assinatura: " + assPing + "\r\n\r\n")
                    .getBytes(StandardCharsets.UTF_8));
            out.flush();
            InputStream in = s.getInputStream();
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] pedaco = new byte[1024];
            int lidos;
            while ((lidos = in.read(pedaco)) != -1) {
                buf.write(pedaco, 0, lidos);
            }
            s.close();
            String resposta = new String(buf.toByteArray(),
                    StandardCharsets.UTF_8);
            System.out.println("RESPOSTA_PING=" + resposta.replace("\r\n", " | "));
            confere(resposta.startsWith("HTTP/1.1 200"),
                    "servidor responde /ping assinado via loopback");
            confere(resposta.contains("\"ok\":true"),
                    "ping devolve ok:true");

            // POST /proposta assinado (corpo entra na assinatura).
            String corpoProposta = "{\"titulo\":\"Teste\",\"itens\":["
                    + "{\"acao\":\"quarentena\","
                    + "\"de\":\"Download/velho.zip\"}]}";
            String respPost = pedirAssinado("POST", "/proposta", corpoProposta);
            confere(respPost.startsWith("HTTP/1.1 200")
                    && respPost.contains("\"aguardando\""),
                    "POST /proposta assinado guarda aguardando");
            String resp409 = pedirAssinado("POST", "/proposta", corpoProposta);
            confere(resp409.startsWith("HTTP/1.1 409"),
                    "segunda proposta com uma aguardando recebe 409");
            String respEstado = pedirAssinado("GET", "/proposta", "");
            confere(respEstado.startsWith("HTTP/1.1 200")
                    && respEstado.contains("\"estado\":\"aguardando\""),
                    "GET /proposta conta o estado");
            String respInvalida = pedirAssinado("POST", "/proposta",
                    "{\"itens\":[{\"acao\":\"apagar\","
                    + "\"de\":\"Download/x.apk\"}]}");
            confere(respInvalida.startsWith("HTTP/1.1 400")
                    || respInvalida.startsWith("HTTP/1.1 409"),
                    "proposta inválida não entra (400, ou 409 com uma aguardando)");
            // v0.7: /mover com a chavinha desligada = 403, nada anda.
            Files.write(new File(raiz, "Download/parado.txt").toPath(),
                    "fica".getBytes(StandardCharsets.UTF_8));
            String corpoMover = "{\"titulo\":\"Teste direto\",\"itens\":[{"
                    + "\"de\":\"Download/parado.txt\","
                    + "\"para\":\"Download/andou.txt\"}]}";
            String resp403 = pedirAssinado("POST", "/mover", corpoMover);
            confere(resp403.startsWith("HTTP/1.1 403")
                    && resp403.contains("mover direto desligado")
                    && new File(raiz, "Download/parado.txt").isFile()
                    && !new File(raiz, "Download/andou.txt").exists(),
                    "/mover desligado responde 403 sem tocar em nada");
            // Chavinha ligada: executa e conta feitos.
            moverDireto[0] = true;
            String respMover = pedirAssinado("POST", "/mover", corpoMover);
            confere(respMover.startsWith("HTTP/1.1 200")
                    && respMover.contains("\"feitos\":1")
                    && new File(raiz, "Download/andou.txt").isFile(),
                    "/mover ligado executa na hora");
            String respQuarentenaDireta = pedirAssinado("POST", "/mover",
                    "{\"itens\":[{\"acao\":\"quarentena\","
                    + "\"de\":\"Download/andou.txt\"}]}");
            confere(respQuarentenaDireta.startsWith("HTTP/1.1 400")
                    && new File(raiz, "Download/andou.txt").isFile(),
                    "quarentena pelo /mover recusa 400 sem mover");
            String respPingDireto = pedirAssinado("GET", "/ping", "");
            confere(respPingDireto.contains("\"moverDireto\":true")
                    && respPingDireto.contains("\"ultimaAcaoDireta\"")
                    && respPingDireto.contains("Teste direto"),
                    "/ping conta chavinha e última ação direta");
            moverDireto[0] = false;

            // v0.6.1: accept resiliente — fecha o socket por baixo
            // do servidor (simula o tropeço) e ele reabre o bind
            // sozinho, sem ninguém religar a ponte.
            java.lang.reflect.Field campo = PonteServidor.class
                    .getDeclaredField("servidor");
            campo.setAccessible(true);
            ((java.net.ServerSocket) campo.get(servidor)).close();
            Thread.sleep(1500);
            String respDepois = pedirAssinado("GET", "/ping", "");
            confere(respDepois.startsWith("HTTP/1.1 200"),
                    "accept resiliente: socket fechado reabre e responde");
        } finally {
            servidor.parar();
        }

        System.out.println(passaram + " testes passaram");
    }
}

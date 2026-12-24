package com.lucas.arquivosdaraposa;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A proposta da Ahri pela ponte — lógica pura, sem Android (testável
 * na JVM). Proposta NÃO é ordem: ela chega, espera na aba Revisar com
 * caixinhas, e só anda com o sim do Lucas. Aqui mora o formato
 * (JSON), a validação (escopo, existência, nada de pasta oculta ou
 * quarentena como destino) e a persistência num arquivinho interno,
 * pra proposta aguardando sobreviver ao fechar o app.
 *
 * Formato que a Ahri manda (POST /proposta, assinado como sempre):
 *   {"titulo":"...","itens":[
 *     {"acao":"mover","de":"Download/x.apk","para":"Download/APKs/x.apk"},
 *     {"acao":"quarentena","de":"Download/velho.zip"},
 *     {"acao":"pasta-vazia","de":"Download/CamScanner"},
 *     {"acao":"quarentena-pasta","de":"RetroArch"}]}
 * Não existe ação de apagar arquivo: quarentena é o máximo que a
 * ponte pede pra arquivo. Pasta VAZIA de verdade (nenhum arquivo em
 * toda a subárvore) pode ser removida — mas só por proposta
 * revisável, nunca direto, e o desfazer recria a estrutura (v0.9,
 * aprovado pelo Lucas). v0.14: pasta de TOPO do escopo também pode
 * (RetroArch, citra-emu), desde que não seja pasta do sistema; ao
 * remover, ela sai do escopo salvo, e o desfazer devolve os dois.
 *
 * v0.15: "quarentena-pasta" manda a pasta INTEIRA pra quarentena como
 * um item só — com subpastas e ocultos dentro (a RetroArch guardava
 * arquivos de nand do Azahar que a ponte nem lista, então não dava
 * pra quarentenar arquivo a arquivo nem remover como vazia). Mesmas
 * proteções da pasta-vazia: nunca pasta do sistema, oculta ou a
 * própria quarentena, dentro do escopo, revalida na execução, e o
 * lote direto recusa — pasta inteira também revisa. Restaurar e
 * desfazer devolvem a pasta ao lugar, sem sobrescrever; apagar de
 * vez continua só o Lucas com digital.
 *
 * v0.7 (regra nova do Lucas): mover/renomear a Ahri faz DIRETO
 * (POST /mover), sem revisão — mas só com a chavinha dos Ajustes
 * ligada por ele com digital. Quarentena continua SOMENTE por
 * proposta revisável, e apagar de vez continua só ele com digital.
 */
public final class PonteProposta {

    public static final int LIMITE_ITENS = 200;
    public static final String AGUARDANDO = "aguardando";
    public static final String EXECUTADA = "executada";
    public static final String RECUSADA = "recusada";

    private PonteProposta() { }

    /** Um item da proposta: mover, quarentena ou remover pasta vazia. */
    public static class Item {
        public String acao;   // "mover" | "quarentena" | "pasta-vazia" | "quarentena-pasta"
        public String de;     // relativo à raiz, ex.: "Download/x.apk"
        public String para;   // só no mover
        public boolean marcado = true;
    }

    /** A proposta inteira + o estado dela pra Ahri consultar depois. */
    public static class Proposta {
        public String titulo = "Proposta da Ahri";
        public final List<Item> itens = new ArrayList<Item>();
        public String estado = AGUARDANDO;
        public int total = 0;
        public int feitos = 0;
        public final List<String> falhas = new ArrayList<String>();
        public long quando = 0; // epoch ms da chegada/decisão

        public boolean aguardando() {
            return AGUARDANDO.equals(estado);
        }
    }

    /**
     * Lê e valida o JSON da proposta. Se qualquer item for inválido, a
     * proposta inteira é recusada (nada fica pendente pela metade) e os
     * problemas voltam em {@code erros}. Devolve null nesse caso.
     */
    public static Proposta analisar(String json, File raiz,
                                    Set<String> escopo, List<String> erros) {
        return analisar(json, raiz, escopo, erros, false);
    }

    /**
     * O lote do POST /mover: mesmo formato, mas SÓ mover/renomear.
     * Item sem "acao" é mover; "quarentena" aqui recusa o lote
     * inteiro — quarentena nunca anda direto, ela revisa.
     */
    public static Proposta analisarMoverDireto(String json, File raiz,
                                               Set<String> escopo,
                                               List<String> erros) {
        return analisar(json, raiz, escopo, erros, true);
    }

    private static Proposta analisar(String json, File raiz,
                                     Set<String> escopo, List<String> erros,
                                     boolean somenteMover) {
        Object raizJson;
        try {
            raizJson = new Json(json).lerValor();
        } catch (Exception e) {
            erros.add("JSON inválido");
            return null;
        }
        if (!(raizJson instanceof Map)) {
            erros.add("a proposta precisa ser um objeto JSON");
            return null;
        }
        Map<?, ?> mapa = (Map<?, ?>) raizJson;
        Proposta proposta = new Proposta();
        Object titulo = mapa.get("titulo");
        if (titulo instanceof String && !((String) titulo).trim().isEmpty()) {
            String t = ((String) titulo).trim();
            proposta.titulo = t.length() > 120 ? t.substring(0, 120) : t;
        }
        Object itensObj = mapa.get("itens");
        if (!(itensObj instanceof List) || ((List<?>) itensObj).isEmpty()) {
            erros.add("a proposta precisa de uma lista \"itens\" com pelo menos 1 item");
            return null;
        }
        List<?> itens = (List<?>) itensObj;
        if (itens.size() > LIMITE_ITENS) {
            erros.add("proposta grande demais: " + itens.size()
                    + " itens (limite " + LIMITE_ITENS + ")");
            return null;
        }
        Set<String> origensVistas = new HashSet<String>();
        Set<String> destinosVistos = new HashSet<String>();
        for (int i = 0; i < itens.size(); i++) {
            String rotulo = "item " + (i + 1) + ": ";
            if (!(itens.get(i) instanceof Map)) {
                erros.add(rotulo + "não é um objeto");
                continue;
            }
            Map<?, ?> m = (Map<?, ?>) itens.get(i);
            Item item = new Item();
            item.acao = texto(m.get("acao"));
            item.de = texto(m.get("de"));
            item.para = texto(m.get("para"));
            if (somenteMover) {
                if (item.acao == null) item.acao = "mover";
                if ("quarentena".equals(item.acao)) {
                    erros.add(rotulo + "quarentena não anda direto: "
                            + "ela continua passando pela revisão do Lucas");
                    continue;
                }
                if ("pasta-vazia".equals(item.acao)) {
                    erros.add(rotulo + "remover pasta vazia não anda "
                            + "direto: remoção continua passando pela "
                            + "revisão do Lucas");
                    continue;
                }
                if ("quarentena-pasta".equals(item.acao)) {
                    erros.add(rotulo + "quarentena de pasta inteira não "
                            + "anda direto: ela continua passando pela "
                            + "revisão do Lucas");
                    continue;
                }
            }
            if (item.de != null && !origensVistas.add(item.de)) {
                erros.add(rotulo + "origem repetida na proposta: " + item.de);
                continue;
            }
            if ("mover".equals(item.acao) && item.para != null
                    && !destinosVistos.add(item.para)) {
                erros.add(rotulo + "destino repetido na proposta: " + item.para);
                continue;
            }
            String problema = validarItem(item, raiz, escopo);
            if (problema != null) {
                erros.add(rotulo + problema);
                continue;
            }
            proposta.itens.add(item);
        }
        // Item dentro de pasta que a mesma proposta remove ou manda
        // inteira pra quarentena: a de fora já leva o de dentro —
        // item redundante só geraria falha na execução, então recusa
        // já na chegada (v0.9 pasta-vazia; v0.15 quarentena-pasta).
        for (Item a : proposta.itens) {
            if (!"pasta-vazia".equals(a.acao)
                    && !"quarentena-pasta".equals(a.acao)) continue;
            for (Item b : proposta.itens) {
                if (a != b && b.de.startsWith(a.de + "/")) {
                    erros.add("item dentro de pasta da proposta: "
                            + b.de + " (a pasta " + a.de
                            + " já leva ele junto)");
                }
            }
        }
        if (!erros.isEmpty()) return null;
        proposta.total = proposta.itens.size();
        proposta.quando = System.currentTimeMillis();
        return proposta;
    }

    /**
     * Valida um item contra o disco e o escopo de AGORA. Usado na
     * chegada e de novo na execução (o mundo pode ter mudado entre a
     * proposta e o sim do Lucas). Null = pode andar.
     */
    public static String validarItem(Item item, File raiz, Set<String> escopo) {
        if (item == null || item.acao == null
                || (!item.acao.equals("mover")
                        && !item.acao.equals("quarentena")
                        && !item.acao.equals("pasta-vazia")
                        && !item.acao.equals("quarentena-pasta"))) {
            return "ação desconhecida (só \"mover\", \"quarentena\", "
                    + "\"pasta-vazia\" ou \"quarentena-pasta\"; apagar "
                    + "arquivo não existe na ponte)";
        }
        if (item.de == null || item.de.trim().isEmpty()) {
            return "falta o \"de\"";
        }
        if (temSegmentoOculto(item.de)) {
            return "origem em pasta oculta não entra: " + item.de;
        }
        File origem;
        try {
            origem = PonteProtocolo.resolverDentroDoEscopo(raiz, escopo, item.de);
        } catch (IOException e) {
            return "não consegui resolver a origem: " + item.de;
        }
        if (origem == null) return "origem fora do escopo: " + item.de;

        if (item.acao.equals("pasta-vazia")) {
            return validarPastaVazia(origem, raiz, item.de);
        }
        if (item.acao.equals("quarentena-pasta")) {
            return validarQuarentenaPasta(origem, raiz, item.de);
        }
        if (!origem.isFile()) return "origem não é um arquivo que existe: " + item.de;

        if (item.acao.equals("quarentena")) return null;

        if (item.para == null || item.para.trim().isEmpty()) {
            return "mover precisa do \"para\"";
        }
        if (temSegmentoOculto(item.para)) {
            return "destino em pasta oculta/quarentena não pode: " + item.para;
        }
        File destino;
        try {
            destino = PonteProtocolo.resolverDentroDoEscopo(raiz, escopo, item.para);
        } catch (IOException e) {
            return "não consegui resolver o destino: " + item.para;
        }
        if (destino == null) return "destino fora do escopo: " + item.para;
        try {
            if (destino.getCanonicalPath().equals(origem.getCanonicalPath())) {
                return "destino é o próprio arquivo: " + item.para;
            }
        } catch (IOException ignorado) { }
        if (destino.isDirectory()) {
            return "destino já é uma pasta: " + item.para;
        }
        // Algum pedaço do caminho do destino já existe como arquivo?
        // Então a pasta de destino nunca vai nascer — avisa já.
        File ancestral = destino.getParentFile();
        while (ancestral != null && !ancestral.equals(raiz)) {
            if (ancestral.exists() && !ancestral.isDirectory()) {
                return "o caminho do destino passa por um arquivo: " + item.para;
            }
            ancestral = ancestral.getParentFile();
        }
        return null;
    }

    // ------------------------------------------- pasta vazia (v0.9)
    // Remover pasta só se ela estiver vazia DE VERDADE: nenhum arquivo
    // em toda a subárvore. Subpastas vazias dentro podem ir junto.
    // v0.14: pasta de topo do escopo pode (RetroArch, citra-emu),
    // menos pasta do sistema, que nunca sai por proposta. Oculta e
    // quarentena já são barradas pelo resolver/segmento oculto.

    /** Pastas do Android: protegidas, nunca removíveis por proposta. */
    static final String[] PASTAS_SISTEMA = {
            "Android", "DCIM", "Pictures", "Movies", "Music",
            "Download", "Documents", "Alarms", "Notifications",
            "Ringtones", "Recordings", "Books"};

    /**
     * Marcadores vazios que emulador/app deixa pra trás: resíduo
     * conhecido, removível junto com a pasta (o desfazer recria as
     * pastas, não os marcadores). Qualquer outro arquivo — oculto ou
     * não — bloqueia e é nomeado no erro.
     */
    static final String[] MARCADORES_RESIDUO = {
            ".nomedia", ".gitkeep", ".keep"};

    /** É pasta do sistema (protegida)? Comparação sem caixa. */
    public static boolean pastaDoSistema(String nomeTopo) {
        if (nomeTopo == null) return true;
        for (String sistema : PASTAS_SISTEMA) {
            if (sistema.equalsIgnoreCase(nomeTopo.trim())) return true;
        }
        return false;
    }

    static boolean marcadorResiduo(File arquivo) {
        if (!arquivo.isFile()
                || java.nio.file.Files.isSymbolicLink(arquivo.toPath())) {
            return false;
        }
        for (String marcador : MARCADORES_RESIDUO) {
            if (marcador.equals(arquivo.getName())) return true;
        }
        return false;
    }

    /** Valida o alvo de um item pasta-vazia já resolvido no escopo. */
    static String validarPastaVazia(File pasta, File raiz, String de) {
        if (!pasta.isDirectory()) {
            return "não é uma pasta que existe: " + de;
        }
        try {
            String raizCanon = raiz.getCanonicalPath();
            String alvoCanon = pasta.getCanonicalPath();
            if (!alvoCanon.startsWith(raizCanon + File.separator)) {
                return "pasta fora da raiz: " + de;
            }
            String dentro = alvoCanon.substring(raizCanon.length() + 1);
            // Um segmento só = pasta de topo do escopo. v0.14: pode,
            // desde que não seja pasta do sistema (essas o Android
            // recria e são intocáveis por proposta).
            if (!dentro.contains(File.separator)
                    && pastaDoSistema(dentro)) {
                return "pasta do sistema não se remove por proposta: "
                        + de;
            }
        } catch (IOException e) {
            return "não consegui resolver a pasta: " + de;
        }
        List<String> bloqueios = new ArrayList<String>();
        coletarBloqueios(pasta, de, bloqueios);
        if (!bloqueios.isEmpty()) {
            StringBuilder msg = new StringBuilder(
                    "pasta não está vazia (" + bloqueios.size()
                    + " arquivo(s) dentro: ");
            int mostrar = Math.min(bloqueios.size(), 5);
            for (int i = 0; i < mostrar; i++) {
                if (i > 0) msg.append(", ");
                msg.append(bloqueios.get(i));
            }
            if (bloqueios.size() > mostrar) {
                msg.append(", e mais ")
                        .append(bloqueios.size() - mostrar);
            }
            return msg.append("): ").append(de).toString();
        }
        return null;
    }

    /**
     * Valida o alvo de um item quarentena-pasta já resolvido no
     * escopo (v0.15): pasta de verdade, nunca link simbólico, nunca
     * pasta do sistema no topo — as mesmas proteções da pasta-vazia,
     * menos a exigência de estar vazia (o ponto é levar tudo junto,
     * ocultos incluídos). Oculta/quarentena já são barradas pelo
     * segmento oculto e pelo resolver de escopo.
     */
    static String validarQuarentenaPasta(File pasta, File raiz, String de) {
        if (java.nio.file.Files.isSymbolicLink(pasta.toPath())) {
            return "link simbólico não vai pra quarentena como pasta: " + de;
        }
        if (!pasta.isDirectory()) {
            return "não é uma pasta que existe: " + de;
        }
        try {
            String raizCanon = raiz.getCanonicalPath();
            String alvoCanon = pasta.getCanonicalPath();
            if (!alvoCanon.startsWith(raizCanon + File.separator)) {
                return "pasta fora da raiz: " + de;
            }
            String dentro = alvoCanon.substring(raizCanon.length() + 1);
            if (!dentro.contains(File.separator)
                    && pastaDoSistema(dentro)) {
                return "pasta do sistema não vai pra quarentena "
                        + "inteira por proposta: " + de;
            }
        } catch (IOException e) {
            return "não consegui resolver a pasta: " + de;
        }
        return null;
    }

    /** Quantos arquivos e quantos bytes moram numa pasta, ocultos junto. */
    public static class ResumoPasta {
        public int arquivos = 0;
        public long tamanho = 0;
    }

    /**
     * Conta arquivos e tamanho da subárvore inteira, incluindo
     * ocultos — pro Revisar mostrar "Pasta inteira: RetroArch
     * (N arquivos, X KB)" antes do sim. Link simbólico conta como
     * um arquivo e não é seguido (o alvo dele não é nosso).
     */
    public static ResumoPasta resumoPasta(File pasta) {
        ResumoPasta resumo = new ResumoPasta();
        resumir(pasta, resumo);
        return resumo;
    }

    private static void resumir(File alvo, ResumoPasta resumo) {
        if (java.nio.file.Files.isSymbolicLink(alvo.toPath())
                || alvo.isFile()) {
            resumo.arquivos++;
            resumo.tamanho += Math.max(0, alvo.length());
            return;
        }
        File[] filhos = alvo.listFiles();
        if (filhos == null) return; // ilegível: conta o que deu pra ver
        for (File filho : filhos) resumir(filho, resumo);
    }

    /**
     * Junta o que impede a remoção, com caminho relativo (só o nome,
     * nunca o conteúdo): arquivo visível, arquivo/pasta oculta
     * desconhecida e link simbólico. Marcador de resíduo conhecido
     * (.nomedia/.gitkeep/.keep) não bloqueia. Pasta ilegível bloqueia
     * nomeada: na dúvida, não remove.
     */
    static void coletarBloqueios(File pasta, String relativo,
                                 List<String> bloqueios) {
        File[] filhos = pasta.listFiles();
        if (filhos == null) {
            bloqueios.add(relativo + "/ (ilegível)");
            return;
        }
        java.util.Arrays.sort(filhos, new java.util.Comparator<File>() {
            @Override public int compare(File a, File b) {
                return a.getName().compareToIgnoreCase(b.getName());
            }
        });
        for (File filho : filhos) {
            String rel = relativo + "/" + filho.getName();
            if (java.nio.file.Files.isSymbolicLink(filho.toPath())) {
                bloqueios.add(rel);
            } else if (filho.isDirectory()) {
                if (filho.getName().startsWith(".")) {
                    // Pasta oculta desconhecida: nomeia e não desce —
                    // o que tem dentro dela não é da nossa conta.
                    bloqueios.add(rel + "/");
                } else {
                    coletarBloqueios(filho, rel, bloqueios);
                }
            } else if (!marcadorResiduo(filho)) {
                bloqueios.add(rel);
            }
        }
    }

    /**
     * True se não há nenhum arquivo de verdade em toda a subárvore —
     * só pastas vazias e marcadores de resíduo conhecidos.
     */
    public static boolean pastaSemArquivos(File pasta) {
        List<String> bloqueios = new ArrayList<String>();
        coletarBloqueios(pasta, pasta.getName(), bloqueios);
        return bloqueios.isEmpty();
    }

    /** A pasta e todas as subpastas dela, da mais funda pra de fora. */
    static List<File> coletarPastas(File pasta) {
        List<File> todas = new ArrayList<File>();
        File[] filhos = pasta.listFiles();
        if (filhos != null) {
            for (File filho : filhos) {
                if (filho.isDirectory()
                        && !java.nio.file.Files.isSymbolicLink(
                                filho.toPath())) {
                    todas.addAll(coletarPastas(filho));
                }
            }
        }
        todas.add(pasta);
        return todas;
    }

    /**
     * Remove a pasta vazia do item, REVALIDANDO na hora: se ela ganhou
     * um arquivo entre a proposta e o sim do Lucas, falha sem apagar
     * nada. Marcadores de resíduo saem junto. As pastas efetivamente
     * removidas voltam em {@code removidas} (pra registrar no
     * histórico e o desfazer recriar a estrutura). Removendo pasta de
     * topo, ela sai do {@code escopo} recebido — quem chama persiste.
     * Null = deu certo; senão o motivo curto.
     */
    public static String removerPastaVazia(Item item, File raiz,
                                           Set<String> escopo,
                                           List<File> removidas) {
        String problema = validarItem(item, raiz, escopo);
        if (problema != null) return problema;
        File pasta;
        try {
            pasta = PonteProtocolo.resolverDentroDoEscopo(raiz, escopo, item.de);
        } catch (IOException e) {
            return "não consegui resolver a pasta: " + item.de;
        }
        if (pasta == null) return "origem fora do escopo: " + item.de;
        for (File alvo : coletarPastas(pasta)) {
            // Última trava, pasta a pasta: só sai marcador de resíduo
            // conhecido; qualquer outra coisa que apareceu no meio
            // do caminho para tudo (o que já saiu era vazio).
            File[] dentro = alvo.listFiles();
            if (dentro == null) {
                return "pasta ganhou conteúdo, não removi: " + item.de;
            }
            for (File filho : dentro) {
                if (marcadorResiduo(filho)) {
                    if (!filho.delete()) {
                        return "não consegui remover o marcador "
                                + filho.getName() + " em " + item.de;
                    }
                } else {
                    return "pasta ganhou conteúdo, não removi: "
                            + item.de;
                }
            }
            if (!alvo.delete()) {
                return "não consegui remover a pasta: " + item.de;
            }
            removidas.add(alvo);
        }
        // Pasta de topo removida sai do escopo: não faz sentido a
        // Ahri continuar autorizada numa pasta que não existe mais.
        tirarDoEscopoSeTopo(escopo, item.de);
        return null;
    }

    /**
     * Pasta de topo que saiu (removida ou quarentenada inteira) sai
     * do escopo autorizado; subpasta não mexe no escopo. True se
     * tirou — quem chama persiste o escopo salvo.
     */
    public static boolean tirarDoEscopoSeTopo(Set<String> escopo,
                                              String de) {
        if (escopo == null || de == null) return false;
        String limpo = de.trim();
        if (limpo.contains("/")) return false;
        return escopo.remove(limpo);
    }

    /** Desfazer: recria a estrutura de pastas vazias removida. */
    public static int recriarPastas(List<File> pastas) {
        int recriadas = 0;
        for (File pasta : pastas) {
            if (pasta.isDirectory()) {
                recriadas++;
            } else if (pasta.mkdirs()) {
                recriadas++;
            }
        }
        return recriadas;
    }

    /**
     * Fareja pastas vazias no escopo (pro botão local "Pastas vazias"
     * do Revisar). Devolve caminhos relativos das pastas vazias "de
     * fora" — se a mãe está vazia inteira, só ela entra na lista, as
     * filhas vão junto na remoção. v0.14: pasta de topo não-sistema
     * vazia inteira também entra (RetroArch, citra-emu); pasta do
     * sistema, oculta e link simbólico nunca.
     */
    public static List<String> encontrarPastasVazias(File raiz,
                                                     Set<String> escopo) {
        List<String> achadas = new ArrayList<String>();
        List<String> nomes = new ArrayList<String>(escopo);
        java.util.Collections.sort(nomes, String.CASE_INSENSITIVE_ORDER);
        for (String nome : nomes) {
            File topo = new File(raiz, nome);
            if (!topo.isDirectory()
                    || java.nio.file.Files.isSymbolicLink(topo.toPath())) {
                continue;
            }
            if (!pastaDoSistema(nome) && pastaSemArquivos(topo)) {
                achadas.add(nome);
                continue; // casca inteira: um item só
            }
            File[] filhos = topo.listFiles();
            if (filhos == null) continue;
            for (File filho : filhos) {
                farejarVazia(filho, nome, achadas);
            }
        }
        return achadas;
    }

    private static void farejarVazia(File pasta, String relativoPai,
                                     List<String> achadas) {
        if (!pasta.isDirectory()
                || pasta.getName().startsWith(".")
                || java.nio.file.Files.isSymbolicLink(pasta.toPath())) {
            return;
        }
        String relativo = relativoPai + "/" + pasta.getName();
        if (pastaSemArquivos(pasta)) {
            achadas.add(relativo);
            return; // as filhas vazias vão junto; não lista de novo
        }
        File[] filhos = pasta.listFiles();
        if (filhos == null) return;
        for (File filho : filhos) farejarVazia(filho, relativo, achadas);
    }

    /** Algum pedaço do caminho começa com "."? (oculto/quarentena) */
    static boolean temSegmentoOculto(String relativo) {
        if (relativo == null) return true;
        for (String parte : relativo.trim().split("/")) {
            if (parte.startsWith(".")) return true;
        }
        return false;
    }

    private static String texto(Object valor) {
        if (!(valor instanceof String)) return null;
        String s = ((String) valor).trim();
        return s.isEmpty() ? null : s;
    }

    // ------------------------------------------------------------ estado

    /** O JSON do GET /proposta: como a última proposta terminou. */
    public static String estadoJson(Proposta proposta) {
        if (proposta == null) {
            return "{\"ok\":true,\"estado\":\"nenhuma\",\"titulo\":null,"
                    + "\"total\":0,\"feitos\":0,\"falhas\":[],\"quando\":0}";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("{\"ok\":true,\"estado\":")
                .append(PonteProtocolo.jsonTexto(proposta.estado))
                .append(",\"titulo\":")
                .append(PonteProtocolo.jsonTexto(proposta.titulo))
                .append(",\"total\":").append(proposta.total)
                .append(",\"feitos\":").append(proposta.feitos)
                .append(",\"falhas\":[");
        for (int i = 0; i < proposta.falhas.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(PonteProtocolo.jsonTexto(proposta.falhas.get(i)));
        }
        sb.append("],\"quando\":").append(proposta.quando).append('}');
        return sb.toString();
    }

    // ------------------------------------------------------- persistência
    // Arquivo interno proposta-ahri.tsv: linhas com campos em Base64
    // (mesmo truque do histórico, pra caminho com tab/espaço não quebrar).

    public static String serializar(Proposta p) {
        StringBuilder sb = new StringBuilder();
        sb.append("estado\t").append(p.estado).append('\n');
        sb.append("titulo\t").append(codificar(p.titulo)).append('\n');
        sb.append("quando\t").append(p.quando).append('\n');
        sb.append("total\t").append(p.total).append('\n');
        sb.append("feitos\t").append(p.feitos).append('\n');
        for (Item item : p.itens) {
            sb.append("item\t").append(item.acao).append('\t')
                    .append(codificar(item.de)).append('\t')
                    .append(codificar(item.para == null ? "" : item.para))
                    .append('\n');
        }
        for (String falha : p.falhas) {
            sb.append("falha\t").append(codificar(falha)).append('\n');
        }
        return sb.toString();
    }

    /** Volta do arquivo interno. Null se não houver nada legível. */
    public static Proposta desserializar(String texto) {
        if (texto == null || texto.trim().isEmpty()) return null;
        Proposta p = new Proposta();
        boolean achouEstado = false;
        for (String linha : texto.split("\n")) {
            String[] partes = linha.split("\t", -1);
            if (partes.length < 2) continue;
            try {
                if (partes[0].equals("estado")) {
                    p.estado = partes[1].trim();
                    achouEstado = true;
                } else if (partes[0].equals("titulo")) {
                    p.titulo = decodificar(partes[1]);
                } else if (partes[0].equals("quando")) {
                    p.quando = Long.parseLong(partes[1].trim());
                } else if (partes[0].equals("total")) {
                    p.total = Integer.parseInt(partes[1].trim());
                } else if (partes[0].equals("feitos")) {
                    p.feitos = Integer.parseInt(partes[1].trim());
                } else if (partes[0].equals("item") && partes.length >= 4) {
                    Item item = new Item();
                    item.acao = partes[1].trim();
                    item.de = decodificar(partes[2]);
                    String para = decodificar(partes[3]);
                    item.para = para.isEmpty() ? null : para;
                    item.marcado = true;
                    p.itens.add(item);
                } else if (partes[0].equals("falha")) {
                    p.falhas.add(decodificar(partes[1]));
                }
            } catch (Exception ignorado) {
                // Linha quebrada não derruba o resto da proposta.
            }
        }
        if (!achouEstado) return null;
        if (p.total == 0) p.total = p.itens.size();
        return p;
    }

    static String codificar(String s) {
        return Base64.getEncoder().encodeToString(
                (s == null ? "" : s).getBytes(StandardCharsets.UTF_8));
    }

    static String decodificar(String s) {
        return new String(Base64.getDecoder().decode(s.trim()),
                StandardCharsets.UTF_8);
    }

    // ------------------------------------------------- mover direto v0.7

    /** O resultado de um lote direto: quantos andaram, o que falhou. */
    public static class Resultado {
        public int feitos = 0;
        public final List<String> falhas = new ArrayList<String>();
    }

    /**
     * Executa um lote de mover/renomear na hora (chavinha ligada).
     * Mesma mecânica segura da proposta aprovada: revalida cada item
     * contra escopo e disco de agora, nunca sobrescreve (colisão
     * ganha sufixo), cria a pasta do destino e registra a leva no
     * histórico — desfazer a última leva continua valendo.
     */
    public static Resultado executarMoverDireto(Proposta lote, File raiz,
                                                Set<String> escopo,
                                                File arquivoHistorico) {
        Resultado resultado = new Resultado();
        String leva = String.valueOf(System.currentTimeMillis());
        List<String> linhasHistorico = new ArrayList<String>();
        for (Item item : lote.itens) {
            String problema = validarItem(item, raiz, escopo);
            if (problema != null) {
                resultado.falhas.add(item.de + " — " + problema);
                continue;
            }
            File origem = new File(raiz, item.de);
            File destinoDesejado = new File(raiz, item.para);
            File pai = destinoDesejado.getParentFile();
            if (pai != null && !pai.isDirectory() && !pai.mkdirs()) {
                resultado.falhas.add(item.de
                        + " — não criei a pasta do destino");
                continue;
            }
            File destino = Organizador.nomeLivre(pai,
                    destinoDesejado.getName());
            String erro = Organizador.moverArquivo(origem, destino);
            if (erro != null) {
                resultado.falhas.add(item.de + " — " + erro);
                continue;
            }
            resultado.feitos++;
            linhasHistorico.add(leva + "\t" + System.currentTimeMillis()
                    + "\t" + codificar(origem.getAbsolutePath())
                    + "\t" + codificar(destino.getAbsolutePath()) + "\n");
        }
        if (!linhasHistorico.isEmpty() && arquivoHistorico != null) {
            try {
                Writer w = new OutputStreamWriter(new FileOutputStream(
                        arquivoHistorico, true), StandardCharsets.UTF_8);
                for (String linha : linhasHistorico) w.write(linha);
                w.close();
            } catch (Exception ignorado) {
                // Sem histórico não há desfazer; o mover já aconteceu.
            }
        }
        return resultado;
    }

    // ------------------------------------------------------------- JSON
    // Parser mínimo (objeto, lista, texto, número, true/false/null) —
    // o suficiente pro formato da proposta, sem biblioteca externa.

    static final class Json {
        private final String s;
        private int pos = 0;

        Json(String s) { this.s = s == null ? "" : s; }

        Object lerValor() {
            Object valor = valor();
            espacos();
            if (pos != s.length()) throw new IllegalArgumentException("sobra no fim");
            return valor;
        }

        private void espacos() {
            while (pos < s.length() && Character.isWhitespace(s.charAt(pos))) pos++;
        }

        private char olhar() {
            espacos();
            if (pos >= s.length()) throw new IllegalArgumentException("fim inesperado");
            return s.charAt(pos);
        }

        private Object valor() {
            char c = olhar();
            if (c == '{') return objeto();
            if (c == '[') return lista();
            if (c == '"') return textoJson();
            if (c == 't') { esperar("true"); return Boolean.TRUE; }
            if (c == 'f') { esperar("false"); return Boolean.FALSE; }
            if (c == 'n') { esperar("null"); return null; }
            return numero();
        }

        private void esperar(String palavra) {
            if (!s.startsWith(palavra, pos)) {
                throw new IllegalArgumentException("esperava " + palavra);
            }
            pos += palavra.length();
        }

        private Map<String, Object> objeto() {
            Map<String, Object> mapa = new LinkedHashMap<String, Object>();
            pos++; // {
            if (olhar() == '}') { pos++; return mapa; }
            while (true) {
                String chave = textoJson();
                if (olhar() != ':') throw new IllegalArgumentException("esperava :");
                pos++;
                mapa.put(chave, valor());
                char c = olhar();
                if (c == '}') { pos++; return mapa; }
                if (c != ',') throw new IllegalArgumentException("esperava , ou }");
                pos++;
            }
        }

        private List<Object> lista() {
            List<Object> itens = new ArrayList<Object>();
            pos++; // [
            if (olhar() == ']') { pos++; return itens; }
            while (true) {
                itens.add(valor());
                char c = olhar();
                if (c == ']') { pos++; return itens; }
                if (c != ',') throw new IllegalArgumentException("esperava , ou ]");
                pos++;
            }
        }

        private String textoJson() {
            if (olhar() != '"') throw new IllegalArgumentException("esperava texto");
            pos++;
            StringBuilder sb = new StringBuilder();
            while (pos < s.length()) {
                char c = s.charAt(pos++);
                if (c == '"') return sb.toString();
                if (c == '\\') {
                    if (pos >= s.length()) break;
                    char e = s.charAt(pos++);
                    switch (e) {
                        case '"': sb.append('"'); break;
                        case '\\': sb.append('\\'); break;
                        case '/': sb.append('/'); break;
                        case 'b': sb.append('\b'); break;
                        case 'f': sb.append('\f'); break;
                        case 'n': sb.append('\n'); break;
                        case 'r': sb.append('\r'); break;
                        case 't': sb.append('\t'); break;
                        case 'u':
                            if (pos + 4 > s.length()) {
                                throw new IllegalArgumentException("\\u curto");
                            }
                            sb.append((char) Integer.parseInt(
                                    s.substring(pos, pos + 4), 16));
                            pos += 4;
                            break;
                        default:
                            throw new IllegalArgumentException("escape inválido");
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new IllegalArgumentException("texto sem fechar");
        }

        private Double numero() {
            int inicio = pos;
            while (pos < s.length()
                    && "-+0123456789.eE".indexOf(s.charAt(pos)) >= 0) {
                pos++;
            }
            if (inicio == pos) throw new IllegalArgumentException("valor inválido");
            return Double.valueOf(s.substring(inicio, pos));
        }
    }
}

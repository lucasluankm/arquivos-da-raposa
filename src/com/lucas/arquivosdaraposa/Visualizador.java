package com.lucas.arquivosdaraposa;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * Visualizador de arquivos (v0.8) — a lógica pura, sem Android.
 *
 * O Lucas cansou de app cheio de propaganda pra ler um PDF ou um
 * Markdown. Então o Arquivos da Raposa aprendeu a mostrar o arquivo
 * ali mesmo, só pra ler, tranquilo: nada aqui edita nem salva.
 *
 * Esta classe decide o tipo pela extensão e transforma o conteúdo em
 * blocos simples que a tela desenha: Markdown vira blocos (título,
 * parágrafo, item de lista, código), .docx vira parágrafos, .csv
 * vira linhas de células e .zip vira a lista do que tem dentro.
 * Sem biblioteca externa: docx e zip são ZIP por dentro
 * (java.util.zip já vem no Java), e o Markdown é um parserzinho
 * próprio, só o básico que aparece num README da vida.
 *
 * Tudo com limite: texto lê no máximo LIMITE_TEXTO_BYTES e avisa se
 * cortou; arquivo gigante não pode travar a tela.
 */
public class Visualizador {

    public static final int LIMITE_TEXTO_BYTES = 2 * 1024 * 1024;
    public static final int LIMITE_LINHAS_CSV = 500;
    public static final int LIMITE_COLUNAS_CSV = 30;
    public static final int LIMITE_ENTRADAS_ZIP = 2000;

    // Tipos que o visualizador sabe mostrar.
    public static final int TIPO_NENHUM = 0;
    public static final int TIPO_PDF = 1;
    public static final int TIPO_TEXTO = 2;
    public static final int TIPO_MARKDOWN = 3;
    public static final int TIPO_IMAGEM = 4;
    public static final int TIPO_DOCX = 5;
    public static final int TIPO_CSV = 6;
    public static final int TIPO_ZIP = 7;
    public static final int TIPO_AUDIO = 8;
    public static final int TIPO_VIDEO = 9;
    public static final int TIPO_HTML = 10; // v0.10
    public static final int TIPO_APK = 11;  // v0.10: oferecer instalar

    /** Um bloco de leitura (Markdown e docx viram listas disto). */
    public static class Bloco {
        public static final int TITULO1 = 1;
        public static final int TITULO2 = 2;
        public static final int TITULO3 = 3;
        public static final int PARAGRAFO = 4;
        public static final int ITEM_LISTA = 5;
        public static final int CODIGO = 6;
        public static final int CITACAO = 7;

        public final int tipo;
        public final String texto; // pode ter **negrito** e `código`

        public Bloco(int tipo, String texto) {
            this.tipo = tipo;
            this.texto = texto;
        }
    }

    /** Resultado de uma leitura de texto, com aviso de corte. */
    public static class TextoLido {
        public final String texto;
        public final boolean truncado;

        public TextoLido(String texto, boolean truncado) {
            this.texto = texto;
            this.truncado = truncado;
        }
    }

    /** Uma entrada de dentro de um .zip. */
    public static class EntradaZip {
        public final String nome;
        public final long tamanho; // -1 se o zip não souber
        public final boolean pasta;

        public EntradaZip(String nome, long tamanho, boolean pasta) {
            this.nome = nome;
            this.tamanho = tamanho;
            this.pasta = pasta;
        }
    }

    /** Que tipo de visualizador este nome de arquivo pede? */
    public static int tipoDoArquivo(String nome) {
        String ext = extensao(nome);
        if (ext.equals("pdf")) return TIPO_PDF;
        if (ext.equals("md") || ext.equals("markdown")) return TIPO_MARKDOWN;
        if (ext.equals("txt") || ext.equals("log") || ext.equals("text")
                || ext.equals("json") || ext.equals("xml")
                || ext.equals("ini") || ext.equals("cfg")) return TIPO_TEXTO;
        if (ext.equals("jpg") || ext.equals("jpeg") || ext.equals("png")
                || ext.equals("webp") || ext.equals("gif")
                || ext.equals("bmp")) return TIPO_IMAGEM;
        if (ext.equals("docx")) return TIPO_DOCX;
        if (ext.equals("csv") || ext.equals("tsv")) return TIPO_CSV;
        if (ext.equals("zip")) return TIPO_ZIP;
        if (ext.equals("mp3") || ext.equals("ogg") || ext.equals("wav")
                || ext.equals("m4a") || ext.equals("aac")
                || ext.equals("opus") || ext.equals("flac")) return TIPO_AUDIO;
        if (ext.equals("mp4") || ext.equals("mov") || ext.equals("webm")
                || ext.equals("3gp") || ext.equals("mkv")) return TIPO_VIDEO;
        if (ext.equals("htm") || ext.equals("html")) return TIPO_HTML;
        if (ext.equals("apk")) return TIPO_APK;
        return TIPO_NENHUM;
    }

    static String extensao(String nome) {
        if (nome == null) return "";
        int ponto = nome.lastIndexOf('.');
        if (ponto < 0 || ponto == nome.length() - 1) return "";
        return nome.substring(ponto + 1).toLowerCase(Locale.ROOT);
    }

    /**
     * Lê um arquivo de texto até o limite, sem travar em arquivo
     * gigante. Tenta UTF-8; se vier muito caractere quebrado,
     * relê como ISO-8859-1 (arquivo antigo do Windows).
     */
    public static TextoLido lerTexto(File arquivo) throws IOException {
        byte[] bytes;
        boolean truncado = false;
        InputStream in = new FileInputStream(arquivo);
        try {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] pedaco = new byte[8192];
            int lidos;
            while ((lidos = in.read(pedaco)) != -1) {
                int cabe = LIMITE_TEXTO_BYTES - buf.size();
                if (lidos > cabe) {
                    if (cabe > 0) buf.write(pedaco, 0, cabe);
                    truncado = true;
                    break;
                }
                buf.write(pedaco, 0, lidos);
            }
            bytes = buf.toByteArray();
        } finally {
            in.close();
        }
        String texto = new String(bytes, StandardCharsets.UTF_8);
        if (contarQuebrados(texto) > Math.max(4, texto.length() / 200)) {
            texto = new String(bytes, Charset.forName("ISO-8859-1"));
        }
        if (texto.startsWith("\uFEFF")) texto = texto.substring(1); // BOM
        return new TextoLido(texto, truncado);
    }

    private static int contarQuebrados(String texto) {
        int n = 0;
        for (int i = 0; i < texto.length(); i++) {
            if (texto.charAt(i) == '\uFFFD') n++;
        }
        return n;
    }

    // ---------------------------------------------------------- Markdown

    /**
     * Markdown básico -> blocos: títulos (#, ##, ###), listas (-, *,
     * 1.), citação (>), bloco de código (```) e parágrafos. O
     * **negrito** e o `código` inline ficam no texto do bloco; quem
     * desenha aplica o estilo. Linha de --- vira separador de
     * parágrafo (some, só quebra o bloco).
     */
    public static List<Bloco> markdownParaBlocos(String markdown) {
        List<Bloco> blocos = new ArrayList<Bloco>();
        if (markdown == null) return blocos;
        String[] linhas = markdown.replace("\r\n", "\n")
                .replace('\r', '\n').split("\n", -1);
        StringBuilder paragrafo = new StringBuilder();
        StringBuilder codigo = null;

        for (String linhaBruta : linhas) {
            String linha = linhaBruta;
            String aparada = linha.trim();

            if (codigo != null) {
                if (aparada.startsWith("```")) {
                    blocos.add(new Bloco(Bloco.CODIGO, codigo.toString()));
                    codigo = null;
                } else {
                    if (codigo.length() > 0) codigo.append('\n');
                    codigo.append(linha);
                }
                continue;
            }
            if (aparada.startsWith("```")) {
                fecharParagrafo(blocos, paragrafo);
                codigo = new StringBuilder();
                continue;
            }
            if (aparada.isEmpty() || aparada.equals("---")
                    || aparada.equals("***") || aparada.equals("___")) {
                fecharParagrafo(blocos, paragrafo);
                continue;
            }
            if (aparada.startsWith("### ")) {
                fecharParagrafo(blocos, paragrafo);
                blocos.add(new Bloco(Bloco.TITULO3, aparada.substring(4).trim()));
            } else if (aparada.startsWith("## ")) {
                fecharParagrafo(blocos, paragrafo);
                blocos.add(new Bloco(Bloco.TITULO2, aparada.substring(3).trim()));
            } else if (aparada.startsWith("# ")) {
                fecharParagrafo(blocos, paragrafo);
                blocos.add(new Bloco(Bloco.TITULO1, aparada.substring(2).trim()));
            } else if (aparada.startsWith("- ") || aparada.startsWith("* ")
                    || aparada.startsWith("+ ")) {
                fecharParagrafo(blocos, paragrafo);
                blocos.add(new Bloco(Bloco.ITEM_LISTA,
                        aparada.substring(2).trim()));
            } else if (ehItemNumerado(aparada)) {
                fecharParagrafo(blocos, paragrafo);
                int ponto = aparada.indexOf(". ");
                blocos.add(new Bloco(Bloco.ITEM_LISTA,
                        aparada.substring(0, ponto + 1) + " "
                                + aparada.substring(ponto + 2).trim()));
            } else if (aparada.startsWith("> ")) {
                fecharParagrafo(blocos, paragrafo);
                blocos.add(new Bloco(Bloco.CITACAO, aparada.substring(2).trim()));
            } else {
                if (paragrafo.length() > 0) paragrafo.append(' ');
                paragrafo.append(aparada);
            }
        }
        if (codigo != null) {
            blocos.add(new Bloco(Bloco.CODIGO, codigo.toString()));
        }
        fecharParagrafo(blocos, paragrafo);
        return blocos;
    }

    private static void fecharParagrafo(List<Bloco> blocos,
                                        StringBuilder paragrafo) {
        if (paragrafo.length() > 0) {
            blocos.add(new Bloco(Bloco.PARAGRAFO, paragrafo.toString()));
            paragrafo.setLength(0);
        }
    }

    private static boolean ehItemNumerado(String linha) {
        int i = 0;
        while (i < linha.length() && Character.isDigit(linha.charAt(i))) i++;
        return i > 0 && i <= 3 && linha.startsWith(". ", i);
    }

    // -------------------------------------------------------------- docx

    /**
     * .docx é um ZIP com word/document.xml dentro. A gente lê esse
     * XML e tira o texto dos parágrafos (&lt;w:p&gt;), marcando
     * título quando o estilo é Heading1/2/3 (ou Título1...). Sem
     * biblioteca: varredura simples de tags, suficiente pra ler.
     */
    public static List<Bloco> docxParaBlocos(File arquivo) throws IOException {
        String xml = null;
        ZipInputStream zip = new ZipInputStream(new FileInputStream(arquivo));
        try {
            ZipEntry entrada;
            while ((entrada = zip.getNextEntry()) != null) {
                if (entrada.getName().equals("word/document.xml")) {
                    xml = lerEntradaTexto(zip, LIMITE_TEXTO_BYTES * 4);
                    break;
                }
            }
        } finally {
            zip.close();
        }
        if (xml == null) {
            throw new IOException("não achei o texto dentro do .docx");
        }
        return documentXmlParaBlocos(xml);
    }

    static List<Bloco> documentXmlParaBlocos(String xml) {
        List<Bloco> blocos = new ArrayList<Bloco>();
        // Cada <w:p ...> ... </w:p> é um parágrafo.
        int pos = 0;
        while (true) {
            int ini = xml.indexOf("<w:p", pos);
            if (ini < 0) break;
            // Garante que é <w:p> ou <w:p ...>, não <w:pPr> etc.
            char depois = ini + 4 < xml.length() ? xml.charAt(ini + 4) : '>';
            if (depois != '>' && depois != ' ' && depois != '\t') {
                pos = ini + 4;
                continue;
            }
            int fim = xml.indexOf("</w:p>", ini);
            if (fim < 0) break;
            String paragrafo = xml.substring(ini, fim);
            pos = fim + 6;

            int tipo = Bloco.PARAGRAFO;
            String estilo = atributoEstilo(paragrafo);
            if (estilo != null) {
                String e = estilo.toLowerCase(Locale.ROOT);
                if (e.contains("heading1") || e.contains("titulo1")
                        || e.contains("título1") || e.equals("title")
                        || e.equals("título")) {
                    tipo = Bloco.TITULO1;
                } else if (e.contains("heading2") || e.contains("titulo2")
                        || e.contains("título2")) {
                    tipo = Bloco.TITULO2;
                } else if (e.contains("heading") || e.contains("titulo")
                        || e.contains("título")) {
                    tipo = Bloco.TITULO3;
                } else if (e.contains("list") || e.contains("lista")) {
                    tipo = Bloco.ITEM_LISTA;
                } else if (e.contains("quote") || e.contains("citacao")
                        || e.contains("citação")) {
                    tipo = Bloco.CITACAO;
                }
            }

            String texto = textoDoParagrafo(paragrafo).trim();
            if (!texto.isEmpty()) blocos.add(new Bloco(tipo, texto));
        }
        return blocos;
    }

    /** O w:val do <w:pStyle .../> dentro do parágrafo, ou null. */
    private static String atributoEstilo(String paragrafo) {
        int i = paragrafo.indexOf("<w:pStyle");
        if (i < 0) return null;
        int v = paragrafo.indexOf("w:val=\"", i);
        if (v < 0) return null;
        int ini = v + 7;
        int fim = paragrafo.indexOf('"', ini);
        if (fim < 0) return null;
        return paragrafo.substring(ini, fim);
    }

    /** Junta os <w:t>...</w:t> do parágrafo; <w:tab/> vira espaço. */
    private static String textoDoParagrafo(String paragrafo) {
        StringBuilder sb = new StringBuilder();
        int pos = 0;
        while (pos < paragrafo.length()) {
            int t = paragrafo.indexOf("<w:t", pos);
            int tab = paragrafo.indexOf("<w:tab", pos);
            int br = paragrafo.indexOf("<w:br", pos);
            int proximo = -1;
            int qual = 0; // 1 texto, 2 tab, 3 quebra
            if (t >= 0) { proximo = t; qual = 1; }
            if (tab >= 0 && (proximo < 0 || tab < proximo)) {
                proximo = tab; qual = 2;
            }
            if (br >= 0 && (proximo < 0 || br < proximo)) {
                proximo = br; qual = 3;
            }
            if (proximo < 0) break;
            if (qual == 2) {
                sb.append(' ');
                pos = proximo + 6;
            } else if (qual == 3) {
                sb.append('\n');
                pos = proximo + 5;
            } else {
                int fechaTag = paragrafo.indexOf('>', proximo);
                if (fechaTag < 0) break;
                // <w:tab> e <w:tbl> também começam com <w:t: só vale
                // se for <w:t> ou <w:t ...> de verdade.
                char depois = proximo + 4 < paragrafo.length()
                        ? paragrafo.charAt(proximo + 4) : '>';
                if (depois != '>' && depois != ' ') {
                    pos = fechaTag + 1;
                    continue;
                }
                int fim = paragrafo.indexOf("</w:t>", fechaTag);
                if (fim < 0) break;
                sb.append(desescaparXml(
                        paragrafo.substring(fechaTag + 1, fim)));
                pos = fim + 6;
            }
        }
        return sb.toString();
    }

    static String desescaparXml(String s) {
        return s.replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&apos;", "'")
                .replace("&amp;", "&");
    }

    private static String lerEntradaTexto(InputStream in, int limite)
            throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] pedaco = new byte[8192];
        int lidos;
        while ((lidos = in.read(pedaco)) != -1) {
            int cabe = limite - buf.size();
            if (lidos > cabe) {
                if (cabe > 0) buf.write(pedaco, 0, cabe);
                break;
            }
            buf.write(pedaco, 0, lidos);
        }
        return new String(buf.toByteArray(), StandardCharsets.UTF_8);
    }

    // --------------------------------------------------------------- CSV

    /**
     * CSV simples: detecta o separador (, ; ou tab) pela primeira
     * linha, respeita aspas com separador dentro e "" escapado.
     * Limita linhas/colunas pra não travar; quem chama avisa se
     * cortou comparando com o total (campo truncado via tamanho).
     */
    public static List<String[]> csvParaLinhas(String texto) {
        List<String[]> linhas = new ArrayList<String[]>();
        if (texto == null || texto.trim().isEmpty()) return linhas;
        char sep = detectarSeparador(texto);

        List<String> celulas = new ArrayList<String>();
        StringBuilder celula = new StringBuilder();
        boolean emAspas = false;
        for (int i = 0; i < texto.length(); i++) {
            char c = texto.charAt(i);
            if (emAspas) {
                if (c == '"') {
                    if (i + 1 < texto.length()
                            && texto.charAt(i + 1) == '"') {
                        celula.append('"');
                        i++;
                    } else {
                        emAspas = false;
                    }
                } else {
                    celula.append(c);
                }
            } else if (c == '"' && celula.length() == 0) {
                emAspas = true;
            } else if (c == sep) {
                celulas.add(celula.toString());
                celula.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < texto.length()
                        && texto.charAt(i + 1) == '\n') i++;
                celulas.add(celula.toString());
                celula.setLength(0);
                adicionarLinha(linhas, celulas);
                celulas = new ArrayList<String>();
                if (linhas.size() >= LIMITE_LINHAS_CSV) return linhas;
            } else {
                celula.append(c);
            }
        }
        if (celula.length() > 0 || !celulas.isEmpty()) {
            celulas.add(celula.toString());
            adicionarLinha(linhas, celulas);
        }
        return linhas;
    }

    private static void adicionarLinha(List<String[]> linhas,
                                       List<String> celulas) {
        boolean vazia = true;
        for (String c : celulas) if (!c.trim().isEmpty()) vazia = false;
        if (vazia && celulas.size() <= 1) return;
        int n = Math.min(celulas.size(), LIMITE_COLUNAS_CSV);
        linhas.add(celulas.subList(0, n).toArray(new String[n]));
    }

    private static char detectarSeparador(String texto) {
        int fim = texto.indexOf('\n');
        String primeira = fim < 0 ? texto : texto.substring(0, fim);
        int virgulas = contar(primeira, ',');
        int pontos = contar(primeira, ';');
        int tabs = contar(primeira, '\t');
        if (tabs >= virgulas && tabs >= pontos && tabs > 0) return '\t';
        if (pontos > virgulas) return ';';
        return ',';
    }

    private static int contar(String s, char c) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == c) n++;
        return n;
    }

    // --------------------------------------------------------------- ZIP

    /** Lista o que tem dentro do .zip, sem extrair nada. */
    public static List<EntradaZip> listarZip(File arquivo) throws IOException {
        List<EntradaZip> entradas = new ArrayList<EntradaZip>();
        ZipFile zip = new ZipFile(arquivo);
        try {
            Enumeration<? extends ZipEntry> todas = zip.entries();
            while (todas.hasMoreElements()
                    && entradas.size() < LIMITE_ENTRADAS_ZIP) {
                ZipEntry e = todas.nextElement();
                entradas.add(new EntradaZip(
                        e.getName(), e.getSize(), e.isDirectory()));
            }
        } finally {
            zip.close();
        }
        return entradas;
    }

    // ------------------------------------------------- v0.10: abrir com

    /** MIME do arquivo pela extensão (pro "abrir com" e instalador). */
    public static String mimeDoArquivo(String nome) {
        String ext = extensao(nome);
        if (ext.equals("pdf")) return "application/pdf";
        if (ext.equals("md") || ext.equals("markdown")) return "text/markdown";
        if (ext.equals("htm") || ext.equals("html")) return "text/html";
        if (ext.equals("csv")) return "text/csv";
        if (ext.equals("docx")) return "application/vnd.openxmlformats-"
                + "officedocument.wordprocessingml.document";
        if (ext.equals("zip")) return "application/zip";
        if (ext.equals("apk")) return "application/vnd.android.package-archive";
        if (ext.equals("jpg") || ext.equals("jpeg")) return "image/jpeg";
        if (ext.equals("png")) return "image/png";
        if (ext.equals("webp")) return "image/webp";
        if (ext.equals("gif")) return "image/gif";
        if (ext.equals("bmp")) return "image/bmp";
        if (ext.equals("mp3")) return "audio/mpeg";
        if (ext.equals("ogg") || ext.equals("opus")) return "audio/ogg";
        if (ext.equals("wav")) return "audio/wav";
        if (ext.equals("m4a")) return "audio/mp4";
        if (ext.equals("aac")) return "audio/aac";
        if (ext.equals("flac")) return "audio/flac";
        if (ext.equals("mp4")) return "video/mp4";
        if (ext.equals("mov")) return "video/quicktime";
        if (ext.equals("webm")) return "video/webm";
        if (ext.equals("3gp")) return "video/3gpp";
        if (ext.equals("mkv")) return "video/x-matroska";
        if (ext.equals("txt") || ext.equals("log") || ext.equals("text")
                || ext.equals("json") || ext.equals("xml")
                || ext.equals("ini") || ext.equals("cfg")) return "text/plain";
        return "application/octet-stream";
    }

    /**
     * Tipo a partir do MIME que veio no intent (o nome pode vir sem
     * extensão, ex.: anexo do WhatsApp). Nome conhecido ganha do MIME
     * genérico; MIME específico ganha de nome sem extensão.
     */
    public static int tipoDoMime(String mime, String nome) {
        int peloNome = tipoDoArquivo(nome);
        if (mime == null) return peloNome;
        String m = mime.toLowerCase(Locale.ROOT).trim();
        int peloMime = TIPO_NENHUM;
        if (m.equals("application/pdf")) peloMime = TIPO_PDF;
        else if (m.equals("text/markdown") || m.equals("text/x-markdown"))
            peloMime = TIPO_MARKDOWN;
        else if (m.equals("text/html")) peloMime = TIPO_HTML;
        else if (m.equals("text/csv") || m.equals("text/comma-separated-values"))
            peloMime = TIPO_CSV;
        else if (m.contains("wordprocessingml")) peloMime = TIPO_DOCX;
        else if (m.equals("application/zip") || m.equals("application/x-zip-compressed"))
            peloMime = TIPO_ZIP;
        else if (m.equals("application/vnd.android.package-archive"))
            peloMime = TIPO_APK;
        else if (m.startsWith("image/")) peloMime = TIPO_IMAGEM;
        else if (m.startsWith("audio/")) peloMime = TIPO_AUDIO;
        else if (m.startsWith("video/")) peloMime = TIPO_VIDEO;
        else if (m.startsWith("text/")) peloMime = TIPO_TEXTO;
        // text/plain é genérico: se o nome diz Markdown/CSV/HTML, vale o nome.
        if (peloMime == TIPO_TEXTO && peloNome != TIPO_NENHUM
                && peloNome != TIPO_TEXTO) return peloNome;
        return peloMime != TIPO_NENHUM ? peloMime : peloNome;
    }

    /** Extensão típica de um MIME, pra nomear a cópia no cache. */
    public static String extensaoDoMime(String mime) {
        if (mime == null) return "";
        String m = mime.toLowerCase(Locale.ROOT).trim();
        if (m.equals("application/pdf")) return "pdf";
        if (m.equals("text/markdown") || m.equals("text/x-markdown")) return "md";
        if (m.equals("text/html")) return "html";
        if (m.equals("text/csv")) return "csv";
        if (m.contains("wordprocessingml")) return "docx";
        if (m.equals("application/zip")) return "zip";
        if (m.equals("application/vnd.android.package-archive")) return "apk";
        if (m.equals("image/jpeg")) return "jpg";
        if (m.equals("image/png")) return "png";
        if (m.equals("image/webp")) return "webp";
        if (m.equals("image/gif")) return "gif";
        if (m.equals("audio/mpeg")) return "mp3";
        if (m.equals("audio/ogg")) return "ogg";
        if (m.equals("video/mp4")) return "mp4";
        if (m.startsWith("text/")) return "txt";
        if (m.startsWith("image/")) return "img";
        if (m.startsWith("audio/")) return "audio";
        if (m.startsWith("video/")) return "video";
        return "";
    }

    /**
     * Nome seguro pra cópia temporária no cache interno: tira caminho,
     * caracteres estranhos e garante extensão (do nome ou do MIME),
     * porque o visualizador decide o tipo pela extensão.
     */
    public static String nomeSeguroCache(String nome, String mime) {
        String base = nome == null ? "" : nome.trim();
        int barra = Math.max(base.lastIndexOf('/'), base.lastIndexOf('\\'));
        if (barra >= 0) base = base.substring(barra + 1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < base.length() && sb.length() < 80; i++) {
            char c = base.charAt(i);
            if (Character.isLetterOrDigit(c) || c == '.' || c == '-'
                    || c == '_' || c == ' ') sb.append(c);
            else sb.append('_');
        }
        base = sb.toString().trim();
        while (base.startsWith(".")) base = base.substring(1);
        if (base.isEmpty() || base.equals(".") || base.equals(".."))
            base = "arquivo";
        if (extensao(base).isEmpty()) {
            String ext = extensaoDoMime(mime);
            if (!ext.isEmpty()) base = base + "." + ext;
        }
        return base;
    }
}

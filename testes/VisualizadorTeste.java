import com.lucas.arquivosdaraposa.Visualizador;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Testes da lógica pura do visualizador (JVM, fora do APK). */
public class VisualizadorTeste {
    static int passaram = 0;

    static void confere(boolean condicao, String nome) {
        if (!condicao) throw new AssertionError("FALHOU: " + nome);
        passaram++;
        System.out.println("ok - " + nome);
    }

    public static void main(String[] args) throws Exception {
        // Tipos por extensão
        confere(Visualizador.tipoDoArquivo("Manual.pdf")
                == Visualizador.TIPO_PDF, "pdf reconhecido");
        confere(Visualizador.tipoDoArquivo("README.MD")
                == Visualizador.TIPO_MARKDOWN, "md reconhecido (maiúsculas)");
        confere(Visualizador.tipoDoArquivo("foto.jpeg")
                == Visualizador.TIPO_IMAGEM, "jpeg reconhecido");
        confere(Visualizador.tipoDoArquivo("carta.docx")
                == Visualizador.TIPO_DOCX, "docx reconhecido");
        confere(Visualizador.tipoDoArquivo("dados.csv")
                == Visualizador.TIPO_CSV, "csv reconhecido");
        confere(Visualizador.tipoDoArquivo("backup.zip")
                == Visualizador.TIPO_ZIP, "zip reconhecido");
        confere(Visualizador.tipoDoArquivo("app.apk")
                == Visualizador.TIPO_APK, "apk oferece instalar (v0.10)");
        confere(Visualizador.tipoDoArquivo("semextensao")
                == Visualizador.TIPO_NENHUM, "sem extensão sem visualizador");

        // Markdown básico
        String md = "# Título\n\nUm parágrafo com **negrito**.\n"
                + "continua aqui.\n\n## Seção\n\n- item um\n- item dois\n\n"
                + "1. primeiro\n2. segundo\n\n> citação calma\n\n"
                + "```\ncodigo();\n```\n\n---\n\nFim.\n";
        List<Visualizador.Bloco> blocos =
                Visualizador.markdownParaBlocos(md);
        confere(blocos.size() == 10, "markdown gera 10 blocos");
        confere(blocos.get(0).tipo == Visualizador.Bloco.TITULO1
                && blocos.get(0).texto.equals("Título"),
                "markdown título 1");
        confere(blocos.get(1).tipo == Visualizador.Bloco.PARAGRAFO
                && blocos.get(1).texto.contains("continua aqui"),
                "markdown parágrafo junta linhas");
        confere(blocos.get(2).tipo == Visualizador.Bloco.TITULO2,
                "markdown título 2");
        confere(blocos.get(3).tipo == Visualizador.Bloco.ITEM_LISTA
                && blocos.get(3).texto.equals("item um"),
                "markdown item de lista");
        confere(blocos.get(5).tipo == Visualizador.Bloco.ITEM_LISTA
                && blocos.get(5).texto.startsWith("1. "),
                "markdown lista numerada mantém número");
        confere(blocos.get(7).tipo == Visualizador.Bloco.CITACAO,
                "markdown citação");
        confere(blocos.get(8).tipo == Visualizador.Bloco.CODIGO
                && blocos.get(8).texto.equals("codigo();"),
                "markdown bloco de código");
        confere(blocos.get(9).texto.equals("Fim."),
                "markdown separador some, parágrafo final fica");

        // CSV com ponto e vírgula, aspas e separador dentro das aspas
        String csv = "nome;cidade;valor\n"
                + "\"Lucas; Luan\";Unaí;10\n"
                + "Maria;\"Belo Horizonte\";\"20\"\"x\"\n";
        List<String[]> linhas = Visualizador.csvParaLinhas(csv);
        confere(linhas.size() == 3, "csv lê 3 linhas");
        confere(linhas.get(0)[1].equals("cidade"),
                "csv detecta ponto e vírgula");
        confere(linhas.get(1)[0].equals("Lucas; Luan"),
                "csv respeita separador dentro das aspas");
        confere(linhas.get(2)[2].equals("20\"x"),
                "csv aspas escapadas viram uma aspa");
        List<String[]> virgula = Visualizador.csvParaLinhas("a,b\n1,2\n");
        confere(virgula.size() == 2 && virgula.get(1)[1].equals("2"),
                "csv com vírgula também vai");

        // docx mínimo montado na hora: ZIP com word/document.xml
        File dir = Files.createTempDirectory("vis-teste").toFile();
        File docx = new File(dir, "carta.docx");
        String xml = "<?xml version=\"1.0\"?>"
                + "<w:document xmlns:w=\"urn:x\"><w:body>"
                + "<w:p><w:pPr><w:pStyle w:val=\"Heading1\"/></w:pPr>"
                + "<w:r><w:t>Querida raposa</w:t></w:r></w:p>"
                + "<w:p><w:r><w:t>Hoje eu li </w:t></w:r>"
                + "<w:r><w:t>sem propaganda &amp; sem pressa.</w:t></w:r></w:p>"
                + "<w:p><w:pPr><w:pStyle w:val=\"ListParagraph\"/></w:pPr>"
                + "<w:r><w:t>item da lista</w:t></w:r></w:p>"
                + "</w:body></w:document>";
        ZipOutputStream zos = new ZipOutputStream(
                new FileOutputStream(docx));
        zos.putNextEntry(new ZipEntry("[Content_Types].xml"));
        zos.write("<Types/>".getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
        zos.putNextEntry(new ZipEntry("word/document.xml"));
        zos.write(xml.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
        zos.close();

        List<Visualizador.Bloco> carta =
                Visualizador.docxParaBlocos(docx);
        confere(carta.size() == 3, "docx gera 3 blocos");
        confere(carta.get(0).tipo == Visualizador.Bloco.TITULO1
                && carta.get(0).texto.equals("Querida raposa"),
                "docx Heading1 vira título");
        confere(carta.get(1).texto.equals(
                "Hoje eu li sem propaganda & sem pressa."),
                "docx junta pedaços e desescapa &amp;");
        confere(carta.get(2).tipo == Visualizador.Bloco.ITEM_LISTA,
                "docx ListParagraph vira item");

        // Zip: lista sem extrair (o próprio docx serve de zip)
        List<Visualizador.EntradaZip> entradas =
                Visualizador.listarZip(docx);
        confere(entradas.size() == 2
                && entradas.get(1).nome.equals("word/document.xml")
                && entradas.get(1).tamanho > 0,
                "zip lista entradas com tamanho");

        // Texto com limite: arquivo maior que o teto corta e avisa
        File grande = new File(dir, "grande.txt");
        byte[] muitos = new byte[Visualizador.LIMITE_TEXTO_BYTES + 100];
        java.util.Arrays.fill(muitos, (byte) 'a');
        Files.write(grande.toPath(), muitos);
        Visualizador.TextoLido lido = Visualizador.lerTexto(grande);
        confere(lido.truncado
                && lido.texto.length() == Visualizador.LIMITE_TEXTO_BYTES,
                "texto gigante corta no limite e avisa");


        // ---- v0.10: abrir com (mime, HTML, APK, nome de cache) ----
        confere(Visualizador.tipoDoArquivo("relatorio.htm")
                == Visualizador.TIPO_HTML, "htm vira HTML");
        confere(Visualizador.tipoDoArquivo("app.apk")
                == Visualizador.TIPO_APK, "apk oferece instalar");
        confere(Visualizador.mimeDoArquivo("a.pdf")
                .equals("application/pdf"), "mime pdf");
        confere(Visualizador.mimeDoArquivo("a.apk")
                .equals("application/vnd.android.package-archive"),
                "mime apk");
        confere(Visualizador.mimeDoArquivo("a.htm").equals("text/html"),
                "mime html");
        confere(Visualizador.tipoDoMime("application/pdf", "sem-extensao")
                == Visualizador.TIPO_PDF, "mime pdf sem nome");
        confere(Visualizador.tipoDoMime("text/plain", "README.md")
                == Visualizador.TIPO_MARKDOWN,
                "text/plain genérico não apaga o .md");
        confere(Visualizador.tipoDoMime("image/png", "foto")
                == Visualizador.TIPO_IMAGEM, "mime imagem");
        confere(Visualizador.tipoDoMime(null, "x.zip")
                == Visualizador.TIPO_ZIP, "sem mime vale o nome");
        confere(Visualizador.nomeSeguroCache(
                "../../etc/passwd", "application/pdf")
                .equals("passwd.pdf"), "cache sem caminho, com extensão");
        confere(Visualizador.nomeSeguroCache("Relatório final?.pdf", null)
                .equals("Relatório final_.pdf"), "cache limpa estranhos");
        confere(Visualizador.nomeSeguroCache(null, "text/html")
                .equals("arquivo.html"), "cache sem nome ganha um");
        confere(Visualizador.nomeSeguroCache("foto", "image/jpeg")
                .equals("foto.jpg"), "cache ganha extensão do mime");

        System.out.println(passaram + " testes passaram");
    }
}

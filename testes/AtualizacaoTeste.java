import com.lucas.arquivosdaraposa.Atualizacao;

/** Testes JVM da checagem de atualização (v0.11). */
public class AtualizacaoTeste {
    private static int passaram = 0;
    private static int total = 0;

    private static void confere(String nome, boolean condicao) {
        total++;
        if (condicao) {
            passaram++;
        } else {
            System.out.println("FALHOU: " + nome);
        }
    }

    public static void main(String[] args) {
        confere("0.10 < 0.11",
                Atualizacao.compararVersoes("0.10", "0.11") < 0);
        confere("0.9 < 0.10 (numérico, não texto)",
                Atualizacao.compararVersoes("0.9", "0.10") < 0);
        confere("0.11 == 0.11",
                Atualizacao.compararVersoes("0.11", "0.11") == 0);
        confere("tag com v igual",
                Atualizacao.compararVersoes("v0.11", "0.11") == 0);
        confere("tag com v maior",
                Atualizacao.compararVersoes("v0.12", "0.11") > 0);
        confere("1.0 > 0.99",
                Atualizacao.compararVersoes("1.0", "0.99") > 0);
        confere("0.11.1 > 0.11",
                Atualizacao.compararVersoes("0.11.1", "0.11") > 0);
        confere("sem atualização na própria versão",
                !Atualizacao.temAtualizacao("v" + Atualizacao.VERSAO_ATUAL));
        confere("com atualização na próxima",
                Atualizacao.temAtualizacao("v0.99"));
        confere("tag nula não atualiza",
                !Atualizacao.temAtualizacao(null));

        String json = "{\"tag_name\":\"v0.12\",\"assets\":["
                + "{\"name\":\"notas.txt\",\"browser_download_url\":"
                + "\"https://example.com/notas.txt\"},"
                + "{\"name\":\"ArquivosDaRaposa-v0.12.apk\","
                + "\"browser_download_url\":"
                + "\"https://example.com/ArquivosDaRaposa-v0.12.apk\"}]}";
        confere("tag do JSON",
                "v0.12".equals(Atualizacao.tagDoJson(json)));
        confere("url do apk do JSON",
                "https://example.com/ArquivosDaRaposa-v0.12.apk"
                        .equals(Atualizacao.urlApkDoJson(json)));
        confere("json sem apk",
                Atualizacao.urlApkDoJson("{\"tag_name\":\"v0.12\"}")
                        == null);
        confere("json nulo", Atualizacao.tagDoJson(null) == null);

        System.out.println(passaram + "/" + total + " testes passaram");
        if (passaram != total) System.exit(1);
    }
}

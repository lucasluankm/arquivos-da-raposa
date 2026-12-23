package com.lucas.arquivosdaraposa;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checagem de atualização (v0.11): lógica pura, sem Android.
 *
 * O app consulta a release mais recente no GitHub público
 * (lucasluankm/arquivos-da-raposa) no máximo 1x por dia e, se a
 * tag for maior que a versão atual, mostra um cartão discreto.
 * Baixar e instalar só acontecem com toque do Lucas — nada aqui
 * atualiza sozinho.
 */
public class Atualizacao {

    public static final String VERSAO_ATUAL = "0.11";
    public static final String URL_LATEST =
            "https://api.github.com/repos/lucasluankm/"
            + "arquivos-da-raposa/releases/latest";

    /** Compara "0.10" com "0.11", aceitando tag com ou sem "v". */
    public static int compararVersoes(String a, String b) {
        int[] pa = partes(a);
        int[] pb = partes(b);
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            int va = i < pa.length ? pa[i] : 0;
            int vb = i < pb.length ? pb[i] : 0;
            if (va != vb) return va < vb ? -1 : 1;
        }
        return 0;
    }

    private static int[] partes(String versao) {
        if (versao == null) return new int[0];
        String limpa = versao.trim();
        if (limpa.startsWith("v") || limpa.startsWith("V")) {
            limpa = limpa.substring(1);
        }
        // Ignora sufixos tipo "-beta" na comparação numérica.
        int traco = limpa.indexOf('-');
        if (traco >= 0) limpa = limpa.substring(0, traco);
        String[] pedacos = limpa.split("\\.");
        int[] resultado = new int[pedacos.length];
        for (int i = 0; i < pedacos.length; i++) {
            try {
                resultado[i] = Integer.parseInt(pedacos[i].trim());
            } catch (NumberFormatException e) {
                resultado[i] = 0;
            }
        }
        return resultado;
    }

    /** true se a tag da release é maior que a versão atual. */
    public static boolean temAtualizacao(String tagRelease) {
        return tagRelease != null
                && compararVersoes(tagRelease, VERSAO_ATUAL) > 0;
    }

    /** Extrai "tag_name" do JSON da release, ou null. */
    public static String tagDoJson(String json) {
        return campo(json, "tag_name");
    }

    /**
     * Extrai a browser_download_url do primeiro asset .apk da
     * release, ou null se não houver.
     */
    public static String urlApkDoJson(String json) {
        if (json == null) return null;
        Matcher m = Pattern.compile(
                "\"browser_download_url\"\\s*:\\s*\"([^\"]+)\"")
                .matcher(json);
        while (m.find()) {
            String url = m.group(1);
            if (url.toLowerCase().endsWith(".apk")) return url;
        }
        return null;
    }

    private static String campo(String json, String nome) {
        if (json == null) return null;
        Matcher m = Pattern.compile(
                "\"" + nome + "\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        return m.find() ? m.group(1) : null;
    }
}

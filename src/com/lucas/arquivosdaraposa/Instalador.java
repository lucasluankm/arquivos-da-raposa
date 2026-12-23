package com.lucas.arquivosdaraposa;

import java.io.File;
import java.util.List;

/**
 * Lógica pura do instalar .apk (v0.13), sem Android — testável na JVM.
 *
 * O bug que ela corrige: o Arquivos da Raposa virou o app padrão pra
 * abrir .apk (ele aparece no "abrir com" desde a v0.10). Ao tocar
 * INSTALAR, o intent de instalação voltava pra ele mesmo, que copiava
 * o arquivo pro cache interno e aí recusava com "salve na Download" —
 * um APK legítimo da Download caía na recusa feita pra cópia de fora.
 * A correção tem duas pernas: nunca escolher o próprio app como
 * instalador, e comparar caminhos canonicalizados dos dois lados
 * (/storage/emulated/0, /sdcard e /storage/self/primary são o mesmo
 * lugar; comparar texto cru erra).
 */
public final class Instalador {

    private Instalador() { }

    /** Instaladores do sistema conhecidos, em ordem de preferência. */
    private static final String[] INSTALADORES_CONHECIDOS = {
            "com.android.packageinstaller",
            "com.google.android.packageinstaller",
            "com.samsung.android.packageinstaller",
    };

    /**
     * O arquivo está dentro da raiz? Canonicaliza os dois lados antes
     * de comparar (symlink /sdcard -> /storage/emulated/0 resolve) e
     * exige fronteira de pasta: /storage/emulated/0-malicioso não é
     * dentro de /storage/emulated/0. ".." escapando também não passa,
     * porque o canonical resolve antes da comparação.
     */
    public static boolean dentroDaRaiz(File raiz, File arquivo) {
        if (raiz == null || arquivo == null) return false;
        try {
            String raizCanonica = raiz.getCanonicalPath();
            String caminho = arquivo.getCanonicalPath();
            return caminho.equals(raizCanonica)
                    || caminho.startsWith(raizCanonica + File.separator);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Escolhe quem instala entre os candidatos que o Android achou pro
     * intent (cada um: {pacote, classe}). Nunca o próprio app — era o
     * loop do bug. Prefere um instalador do sistema conhecido; sem
     * nenhum conhecido, o primeiro que não seja a gente. Null se só
     * houver a gente (aí quem chama mostra a mensagem calma).
     */
    public static String[] escolherInstalador(
            List<String[]> candidatos, String meuPacote) {
        if (candidatos == null) return null;
        for (String conhecido : INSTALADORES_CONHECIDOS) {
            for (String[] c : candidatos) {
                if (c != null && c.length >= 2
                        && conhecido.equals(c[0])
                        && !conhecido.equals(meuPacote)) {
                    return c;
                }
            }
        }
        for (String[] c : candidatos) {
            if (c != null && c.length >= 2 && c[0] != null
                    && !c[0].equals(meuPacote)) {
                return c;
            }
        }
        return null;
    }
}

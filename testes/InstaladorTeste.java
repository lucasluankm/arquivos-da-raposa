import com.lucas.arquivosdaraposa.Instalador;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Testes JVM do instalar .apk (v0.13): caminho e escolha do instalador. */
public class InstaladorTeste {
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

    public static void main(String[] args) throws Exception {
        // Um "armazenamento" de mentira com Download/APKs e um symlink
        // estilo /sdcard -> /storage/emulated/0.
        File base = Files.createTempDirectory("raposa-teste").toFile();
        File raiz = new File(base, "storage/emulated/0");
        File download = new File(raiz, "Download");
        File apks = new File(download, "APKs");
        apks.mkdirs();
        File apk = new File(download, "Arquivos da Raposa v0.11.apk");
        apk.createNewFile();
        File apkSub = new File(apks, "outro.apk");
        apkSub.createNewFile();
        File cache = new File(base, "cache/de-fora");
        cache.mkdirs();
        File copia = new File(cache, "Arquivos da Raposa v0.11.apk");
        copia.createNewFile();
        File sdcard = new File(base, "sdcard");
        Files.createSymbolicLink(sdcard.toPath(), raiz.toPath());
        File irmao = new File(base, "storage/emulated/0-malicioso");
        irmao.mkdirs();
        File apkIrmao = new File(irmao, "x.apk");
        apkIrmao.createNewFile();

        confere("APK na Download está dentro",
                Instalador.dentroDaRaiz(raiz, apk));
        confere("APK em subpasta está dentro",
                Instalador.dentroDaRaiz(raiz, apkSub));
        confere("forma /sdcard (symlink) está dentro",
                Instalador.dentroDaRaiz(raiz,
                        new File(sdcard, "Download/" + apk.getName())));
        confere("raiz pela forma /sdcard também",
                Instalador.dentroDaRaiz(sdcard, apk));
        confere("cópia no cache está fora",
                !Instalador.dentroDaRaiz(raiz, copia));
        confere(".. escapando está fora",
                !Instalador.dentroDaRaiz(raiz,
                        new File(download, "../../cache/de-fora/"
                                + copia.getName())));
        confere("pasta irmã com prefixo igual está fora",
                !Instalador.dentroDaRaiz(raiz, apkIrmao));
        confere("nulo está fora",
                !Instalador.dentroDaRaiz(raiz, null)
                        && !Instalador.dentroDaRaiz(null, apk));

        String meu = "com.lucas.arquivosdaraposa";
        List<String[]> soEu = new ArrayList<String[]>();
        soEu.add(new String[]{meu, meu + ".MainActivity"});
        confere("só eu de candidato: ninguém instala",
                Instalador.escolherInstalador(soEu, meu) == null);

        List<String[]> comSistema = new ArrayList<String[]>();
        comSistema.add(new String[]{meu, meu + ".MainActivity"});
        comSistema.add(new String[]{"com.outro.gerenciador",
                "com.outro.gerenciador.Instalar"});
        comSistema.add(new String[]{"com.google.android.packageinstaller",
                "com.android.packageinstaller.InstallStart"});
        String[] escolhido = Instalador.escolherInstalador(comSistema, meu);
        confere("prefere instalador do sistema, nunca eu",
                escolhido != null
                        && "com.google.android.packageinstaller"
                                .equals(escolhido[0]));

        List<String[]> semConhecido = new ArrayList<String[]>();
        semConhecido.add(new String[]{meu, meu + ".MainActivity"});
        semConhecido.add(new String[]{"com.outro.gerenciador",
                "com.outro.gerenciador.Instalar"});
        escolhido = Instalador.escolherInstalador(semConhecido, meu);
        confere("sem conhecido: primeiro que não sou eu",
                escolhido != null
                        && "com.outro.gerenciador".equals(escolhido[0]));
        confere("lista nula: ninguém",
                Instalador.escolherInstalador(null, meu) == null);

        System.out.println("InstaladorTeste: " + passaram + "/" + total);
        if (passaram != total) System.exit(1);
    }
}

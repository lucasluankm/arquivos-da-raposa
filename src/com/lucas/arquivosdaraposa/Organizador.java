package com.lucas.arquivosdaraposa;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.util.Locale;

/**
 * As regras do botão "Organizar arquivos" — lógica pura, sem Android,
 * pra dar pra testar fora do celular.
 *
 * A ideia é simples e determinística: cada arquivo solto numa pasta
 * autorizada vai pra uma subpasta de categoria dentro da MESMA pasta,
 * escolhida só pela extensão. Nada de adivinhar conteúdo.
 */
public final class Organizador {

    private Organizador() { }

    /** Extensão em minúsculas, sem o ponto. "" se não tiver. */
    static String extensao(String nome) {
        int ponto = nome.lastIndexOf('.');
        if (ponto <= 0 || ponto == nome.length() - 1) return "";
        return nome.substring(ponto + 1).toLowerCase(Locale.ROOT);
    }

    /** A subpasta de categoria pra este arquivo. */
    static String categoriaPara(String nomeArquivo) {
        String ext = extensao(nomeArquivo);
        if (ext.equals("pdf")) return "PDFs";
        if (ext.equals("jpg") || ext.equals("jpeg") || ext.equals("png")
                || ext.equals("gif") || ext.equals("webp") || ext.equals("heic")
                || ext.equals("bmp") || ext.equals("svg")) return "Imagens";
        if (ext.equals("mp4") || ext.equals("mkv") || ext.equals("mov")
                || ext.equals("avi") || ext.equals("webm")) return "Vídeos";
        if (ext.equals("mp3") || ext.equals("ogg") || ext.equals("wav")
                || ext.equals("flac") || ext.equals("m4a") || ext.equals("aac")
                || ext.equals("opus")) return "Áudios";
        if (ext.equals("doc") || ext.equals("docx") || ext.equals("txt")
                || ext.equals("md") || ext.equals("rtf")
                || ext.equals("odt")) return "Documentos";
        if (ext.equals("xls") || ext.equals("xlsx") || ext.equals("csv")
                || ext.equals("ods")) return "Planilhas";
        if (ext.equals("ppt") || ext.equals("pptx")
                || ext.equals("odp")) return "Apresentações";
        if (ext.equals("zip") || ext.equals("rar") || ext.equals("7z")
                || ext.equals("tar") || ext.equals("gz")) return "Compactados";
        if (ext.equals("apk")) return "APKs";
        if (ext.equals("epub") || ext.equals("mobi")) return "Livros";
        return "Outros";
    }

    /**
     * Um nome livre dentro de {@code pasta} pra {@code nomeDesejado}.
     * NUNCA sobrescreve: se já existe, vira "nome (1).ext", "nome (2).ext"…
     */
    public static File nomeLivre(File pasta, String nomeDesejado) {
        File candidato = new File(pasta, nomeDesejado);
        if (!candidato.exists()) return candidato;
        int ponto = nomeDesejado.lastIndexOf('.');
        String base = ponto > 0 ? nomeDesejado.substring(0, ponto) : nomeDesejado;
        String ext = ponto > 0 ? nomeDesejado.substring(ponto) : "";
        for (int i = 1; ; i++) {
            candidato = new File(pasta, base + " (" + i + ")" + ext);
            if (!candidato.exists()) return candidato;
        }
    }

    /**
     * Move uma PASTA inteira sem sobrescrever (v0.15, quarentena de
     * pasta): rename quando dá — mesmo armazenamento, é instantâneo
     * e leva ocultos e subpastas junto. Se o rename falhar, copia a
     * árvore inteira conferindo o tamanho de cada arquivo e só então
     * apaga a origem; cópia incompleta apaga o destino parcial e
     * mantém o original. Link simbólico é recriado como link, sem
     * seguir o alvo. Null = deu certo; senão o motivo curto.
     */
    public static String moverPasta(File origem, File destino) {
        if (!origem.isDirectory()
                || Files.isSymbolicLink(origem.toPath())) {
            return "não encontrei mais a pasta";
        }
        if (destino.exists()) return "destino já existe, não sobrescrevo";
        if (origem.renameTo(destino)) return null;
        String erro = copiarArvore(origem, destino);
        if (erro != null) {
            apagarArvore(destino); // parcial não fica pra trás
            return erro;
        }
        if (!apagarArvore(origem)) {
            return "copiei a pasta, mas não apaguei a original";
        }
        return null;
    }

    /** Copia a árvore conferindo tamanho arquivo a arquivo. */
    private static String copiarArvore(File origem, File destino) {
        if (Files.isSymbolicLink(origem.toPath())) {
            try {
                Files.createSymbolicLink(destino.toPath(),
                        Files.readSymbolicLink(origem.toPath()));
                return null;
            } catch (Exception e) {
                return "erro ao copiar link simbólico";
            }
        }
        if (origem.isFile()) {
            String erro = moverArquivoCopia(origem, destino);
            return erro;
        }
        if (!destino.mkdirs() && !destino.isDirectory()) {
            return "não criei a pasta do destino";
        }
        File[] filhos = origem.listFiles();
        if (filhos == null) return "pasta ilegível: " + origem.getName();
        for (File filho : filhos) {
            String erro = copiarArvore(filho,
                    new File(destino, filho.getName()));
            if (erro != null) return erro;
        }
        return null;
    }

    /** Copia um arquivo conferindo o tamanho, sem apagar a origem. */
    private static String moverArquivoCopia(File origem, File destino) {
        try {
            FileInputStream in = new FileInputStream(origem);
            FileOutputStream out = new FileOutputStream(destino);
            byte[] buf = new byte[64 * 1024];
            int lidos;
            while ((lidos = in.read(buf)) > 0) out.write(buf, 0, lidos);
            out.flush();
            out.close();
            in.close();
            if (destino.length() != origem.length()) {
                return "cópia incompleta, mantive o original";
            }
            return null;
        } catch (Exception e) {
            return "erro ao copiar arquivo";
        }
    }

    /**
     * Apaga uma árvore inteira, de dentro pra fora, sem seguir link
     * simbólico (apaga o link, nunca o alvo). True se sumiu tudo.
     * Só é chamado depois de cópia conferida ou com a digital do
     * Lucas na quarentena — apagar de vez continua decisão dele.
     */
    public static boolean apagarArvore(File alvo) {
        if (alvo == null || !alvo.exists()) return true;
        if (alvo.isDirectory()
                && !Files.isSymbolicLink(alvo.toPath())) {
            File[] filhos = alvo.listFiles();
            if (filhos == null) return false;
            boolean tudo = true;
            for (File filho : filhos) {
                if (!apagarArvore(filho)) tudo = false;
            }
            if (!tudo) return false;
        }
        return alvo.delete();
    }

    /**
     * Move sem sobrescrever (rename; se falhar, copia, confere o
     * tamanho e só então apaga a origem). Retorna null se deu certo,
     * ou o motivo curto. É a mecânica única de mover do app inteiro:
     * organizador, proposta da Ahri e quarentena passam por aqui.
     */
    public static String moverArquivo(File origem, File destino) {
        if (!origem.isFile()) return "não encontrei mais o arquivo";
        if (destino.exists()) return "destino já existe, não sobrescrevo";
        if (origem.renameTo(destino)) return null;
        try {
            FileInputStream in = new FileInputStream(origem);
            FileOutputStream out = new FileOutputStream(destino);
            byte[] buf = new byte[64 * 1024];
            int lidos;
            while ((lidos = in.read(buf)) > 0) out.write(buf, 0, lidos);
            out.flush();
            out.close();
            in.close();
            if (destino.length() != origem.length()) {
                destino.delete();
                return "cópia incompleta, mantive o original";
            }
            if (!origem.delete()) {
                return "copiei, mas não apaguei o original";
            }
            return null;
        } catch (Exception e) {
            if (destino.exists() && destino.length() != origem.length()) {
                destino.delete();
            }
            return "erro ao mover";
        }
    }
}

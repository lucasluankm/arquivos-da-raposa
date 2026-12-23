package com.lucas.arquivosdaraposa;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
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

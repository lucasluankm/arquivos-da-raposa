package com.lucas.arquivosdaraposa;

import java.util.ArrayList;
import java.util.List;

/**
 * A quarentena: uma lixeira com volta. Os arquivos moram numa pasta
 * oculta na raiz do armazenamento (.arquivos-raposa-quarentena/) e os
 * metadados — de onde cada um veio, quando, tamanho — num arquivinho
 * interno do app (quarentena.tsv, caminhos em Base64 como no
 * histórico). Restaurar é um toque; apagar de vez só com a digital do
 * Lucas, na aba Quarentena. A ponte nunca enxerga esta pasta: ela é
 * oculta e fora do escopo.
 */
public final class Quarentena {

    /** Pasta oculta na raiz onde os arquivos esperam a decisão. */
    public static final String PASTA = ".arquivos-raposa-quarentena";

    private Quarentena() { }

    /** Um arquivo guardado na quarentena. */
    public static class Registro {
        public String guardado;  // nome dentro da pasta de quarentena
        public String original;  // caminho relativo de onde veio
        public long quando;      // epoch ms
        public long tamanho;

        /** O nome que o arquivo tinha (último pedaço do caminho). */
        public String nomeOriginal() {
            int barra = original == null ? -1 : original.lastIndexOf('/');
            return barra >= 0 ? original.substring(barra + 1) : original;
        }

        /** A pasta de onde ele veio ("" se era a raiz). */
        public String pastaOriginal() {
            int barra = original == null ? -1 : original.lastIndexOf('/');
            return barra >= 0 ? original.substring(0, barra) : "";
        }
    }

    /** Uma linha do quarentena.tsv. */
    public static String codificarLinha(Registro r) {
        return PonteProposta.codificar(r.guardado) + "\t"
                + PonteProposta.codificar(r.original) + "\t"
                + r.quando + "\t" + r.tamanho;
    }

    /** Volta de uma linha. Null se a linha estiver quebrada. */
    public static Registro decodificarLinha(String linha) {
        if (linha == null) return null;
        String[] partes = linha.split("\t", -1);
        if (partes.length != 4) return null;
        try {
            Registro r = new Registro();
            r.guardado = PonteProposta.decodificar(partes[0]);
            r.original = PonteProposta.decodificar(partes[1]);
            r.quando = Long.parseLong(partes[2].trim());
            r.tamanho = Long.parseLong(partes[3].trim());
            if (r.guardado.isEmpty() || r.original.isEmpty()) return null;
            return r;
        } catch (Exception e) {
            return null;
        }
    }

    public static String serializar(List<Registro> registros) {
        StringBuilder sb = new StringBuilder();
        for (Registro r : registros) sb.append(codificarLinha(r)).append('\n');
        return sb.toString();
    }

    public static List<Registro> desserializar(String texto) {
        List<Registro> lista = new ArrayList<Registro>();
        if (texto == null) return lista;
        for (String linha : texto.split("\n")) {
            Registro r = decodificarLinha(linha.trim());
            if (r != null) lista.add(r);
        }
        return lista;
    }
}

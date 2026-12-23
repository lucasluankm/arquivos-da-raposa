package com.lucas.arquivosdaraposa;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Ponte com a Ahri — o protocolo, sem Android (testável na JVM).
 *
 * A estrada é a rede privada do Tailscale (WireGuard cifra o caminho),
 * então aqui não precisamos de AES próprio: o que falta é provar QUEM
 * está batendo na portinha. Isso é o código de pareamento + assinatura
 * HMAC-SHA256 de cada pedido, com carimbo de tempo e nonce de uso único
 * pra um pedido capturado não poder ser repetido (anti-replay).
 */
public final class PonteProtocolo {

    /** Sem I, L, O, 0 e 1 — nada que se confunda ao ler/ditar. */
    static final String ALFABETO = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";

    /** Janela aceita pro carimbo de tempo do pedido: 5 minutos. */
    static final long JANELA_SEGUNDOS = 300;

    private PonteProtocolo() { }

    /** Código novo no formato XXXX-XXXX-XXXX-XXXX. */
    public static String gerarCodigo(SecureRandom aleatorio) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 16; i++) {
            if (i > 0 && i % 4 == 0) sb.append('-');
            sb.append(ALFABETO.charAt(aleatorio.nextInt(ALFABETO.length())));
        }
        return sb.toString();
    }

    /** "abcd-efgh" e "ABCDEFGH" são o mesmo código. */
    public static String normalizarCodigo(String codigo) {
        if (codigo == null) return "";
        StringBuilder sb = new StringBuilder();
        String maiusculas = codigo.toUpperCase(Locale.ROOT);
        for (int i = 0; i < maiusculas.length(); i++) {
            char c = maiusculas.charAt(i);
            if ((c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')) sb.append(c);
        }
        return sb.toString();
    }

    /** A chave do HMAC é o SHA-256 do código normalizado. */
    static byte[] chaveDoCodigo(String codigo) throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(
                normalizarCodigo(codigo).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Assinatura de um pedido: HMAC-SHA256 em hex, sobre
     * metodo \n caminhoComQuery \n timestamp \n nonce \n corpo.
     * O ponte.py monta exatamente a mesma mensagem do outro lado.
     */
    public static String assinar(String codigo, String metodo,
                                 String caminhoComQuery, long timestamp,
                                 String nonce, String corpo) throws Exception {
        String mensagem = metodo + "\n" + caminhoComQuery + "\n" + timestamp
                + "\n" + nonce + "\n" + (corpo == null ? "" : corpo);
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(chaveDoCodigo(codigo), "HmacSHA256"));
        return hex(mac.doFinal(mensagem.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * Confere carimbo de tempo (janela de 5 min) e assinatura, comparando
     * em tempo constante pra não vazar quantos caracteres acertaram.
     * O nonce é conferido à parte, no AntiReplay, e só depois da
     * assinatura válida — senão um estranho poderia "queimar" nonces.
     */
    public static boolean assinaturaValida(String codigo, String metodo,
                                           String caminhoComQuery, long timestamp,
                                           String nonce, String corpo,
                                           String assinaturaRecebida,
                                           long agoraSegundos) {
        if (assinaturaRecebida == null || nonce == null || nonce.isEmpty()
                || nonce.length() > 128) {
            return false;
        }
        if (Math.abs(agoraSegundos - timestamp) > JANELA_SEGUNDOS) return false;
        try {
            String esperada = assinar(codigo, metodo, caminhoComQuery,
                    timestamp, nonce, corpo);
            return MessageDigest.isEqual(
                    esperada.getBytes(StandardCharsets.UTF_8),
                    assinaturaRecebida.trim().toLowerCase(Locale.ROOT)
                            .getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return false;
        }
    }

    /** Nonces já usados nesta sessão da ponte. */
    public static final class AntiReplay {
        private final Set<String> usados = new HashSet<String>();

        /** true se o nonce é novo (e fica registrado); false se repetido. */
        public synchronized boolean registrarSeNovo(String nonce) {
            return usados.add(nonce);
        }
    }

    /**
     * Resolve um caminho relativo ("Download" ou "Download/PDFs") dentro
     * da raiz, SÓ se o primeiro segmento for uma pasta autorizada do
     * escopo. Canonicaliza antes de conferir, então "Download/../DCIM"
     * e links simbólicos que escapam caem fora. Devolve null se estiver
     * fora do escopo ou for a raiz em si.
     */
    public static File resolverDentroDoEscopo(File raiz, Set<String> escopo,
                                              String relativo) throws IOException {
        if (relativo == null) return null;
        String limpo = relativo.trim();
        if (limpo.isEmpty() || limpo.startsWith("/") || limpo.startsWith("\\")) {
            return null;
        }
        File raizCanon = raiz.getCanonicalFile();
        File alvo = new File(raizCanon, limpo).getCanonicalFile();
        String caminhoRaiz = raizCanon.getPath();
        String caminhoAlvo = alvo.getPath();
        if (!caminhoAlvo.startsWith(caminhoRaiz + File.separator)) return null;
        String dentro = caminhoAlvo.substring(caminhoRaiz.length() + 1);
        String[] partes = dentro.split("/");
        // Pasta oculta nunca entra na ponte — é onde mora a quarentena.
        for (String parte : partes) {
            if (parte.startsWith(".")) return null;
        }
        if (!escopo.contains(partes[0])) return null;
        return alvo;
    }

    /** Escapa um texto pra entrar numa string JSON. */
    public static String jsonTexto(String s) {
        StringBuilder sb = new StringBuilder();
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        sb.append('"');
        return sb.toString();
    }

    static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b & 0xff));
        return sb.toString();
    }
}

package com.lucas.arquivosdaraposa;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HashSet;
import java.util.Set;

/**
 * O estado compartilhado da ponte (v0.6.1): quem manda é o
 * PonteService, a tela só olha. Antes o servidor vivia na
 * MainActivity — trocar de app ou o Android destruir a tela podia
 * matar a sessão em silêncio, com o cartão achando que estava
 * ligada. Agora servidor, prazo e proposta moram aqui, em campos
 * estáticos voláteis (o processo é um só), e a tela se registra
 * como ouvinte pra refletir o estado real ao abrir.
 */
public final class PonteSessao {

    // Mesmas chaves de sempre nas SharedPreferences (não mudar:
    // é o que preserva escopo e código ao instalar por cima).
    static final String PREFS = "arquivos_da_raposa";
    static final String PREF_ESCOPO = "escopo";
    static final String PREF_CODIGO = "codigo_pareamento";
    static final String PREF_MOVER_DIRETO = "mover_direto";
    private static final String PROPOSTA_ARQUIVO = "proposta-ahri.tsv";

    /** A tela escuta pra atualizar cartão/selo sem ficar perguntando. */
    public interface Ouvinte {
        void mudou();
        void propostaChegou();
    }

    private static volatile Context appContext;
    private static volatile PonteServidor servidor;
    private static volatile PonteServidor ultimoServidor; // diagnóstico
    private static volatile long ateMs = 0; // 0 = desligada
    private static volatile Ouvinte ouvinte;
    private static PonteProposta.Proposta proposta; // sob synchronized

    private PonteSessao() { }

    public static void init(Context contexto) {
        if (contexto != null) appContext = contexto.getApplicationContext();
        synchronized (PonteSessao.class) {
            if (proposta == null && appContext != null) {
                proposta = lerPropostaDoArquivo();
            }
        }
    }

    public static void setOuvinte(Ouvinte novo) { ouvinte = novo; }

    public static void limparOuvinte(Ouvinte quem) {
        if (ouvinte == quem) ouvinte = null;
    }

    private static void avisarMudou() {
        Ouvinte o = ouvinte;
        if (o != null) o.mudou();
    }

    // ------------------------------------------------------------ sessão

    public static boolean ligada() {
        return servidor != null && System.currentTimeMillis() < ateMs;
    }

    public static long ateMs() { return ateMs; }

    public static long restanteMin() {
        long restanteMs = ateMs - System.currentTimeMillis();
        return Math.max(0, (restanteMs + 59999) / 60000);
    }

    public static PonteServidor servidor() { return servidor; }

    /** O servidor atual ou o último que existiu (última visita). */
    public static PonteServidor ultimoServidor() {
        PonteServidor s = servidor;
        return s != null ? s : ultimoServidor;
    }

    /** O serviço chama quando o servidor subiu de verdade. */
    static synchronized void registrarLigada(PonteServidor novo, long ate) {
        servidor = novo;
        ultimoServidor = novo;
        ateMs = ate;
        avisarMudou();
    }

    /** Desliga a sessão (prazo, botão ou notificação). Idempotente. */
    public static synchronized void desligar() {
        PonteServidor s = servidor;
        servidor = null;
        ateMs = 0;
        if (s != null) {
            ultimoServidor = s;
            s.parar();
        }
        avisarMudou();
    }

    // ------------------------------------------------- proposta da Ahri

    public static synchronized PonteProposta.Proposta propostaAtual() {
        return proposta;
    }

    /** Chamado pela ponte (outra thread): uma aguardando por vez. */
    static synchronized boolean guardarPropostaPendente(
            PonteProposta.Proposta nova) {
        if (proposta != null && proposta.aguardando()) return false;
        proposta = nova;
        salvarProposta();
        return true;
    }

    static synchronized PonteProposta.Proposta estadoProposta() {
        return proposta;
    }

    public static synchronized void salvarProposta() {
        if (appContext == null) return;
        try {
            Writer w = new OutputStreamWriter(new FileOutputStream(
                    new File(appContext.getFilesDir(), PROPOSTA_ARQUIVO),
                    false), StandardCharsets.UTF_8);
            if (proposta != null) {
                w.write(PonteProposta.serializar(proposta));
            }
            w.close();
        } catch (Exception ignorado) { }
    }

    private static PonteProposta.Proposta lerPropostaDoArquivo() {
        try {
            File f = new File(appContext.getFilesDir(), PROPOSTA_ARQUIVO);
            if (!f.isFile()) return null;
            StringBuilder sb = new StringBuilder();
            BufferedReader r = new BufferedReader(new InputStreamReader(
                    new FileInputStream(f), StandardCharsets.UTF_8));
            String linha;
            while ((linha = r.readLine()) != null) sb.append(linha).append('\n');
            r.close();
            return PonteProposta.desserializar(sb.toString());
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------- chavinha do mover direto

    /** Padrão desligada: só o Lucas liga, com digital, nos Ajustes. */
    public static boolean moverDiretoLigado() {
        if (appContext == null) return false;
        return appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(PREF_MOVER_DIRETO, false);
    }

    public static void setMoverDireto(boolean ligado) {
        if (appContext == null) return;
        appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(PREF_MOVER_DIRETO, ligado).apply();
    }

    // ------------------------------------------- o que o servidor lê

    /** A Fonte do PonteServidor, sem depender da tela existir. */
    static PonteServidor.Fonte fonte() {
        return new PonteServidor.Fonte() {
            @Override public File raiz() {
                return Environment.getExternalStorageDirectory();
            }

            @Override public Set<String> escopo() {
                SharedPreferences prefs = appContext.getSharedPreferences(
                        PREFS, Context.MODE_PRIVATE);
                Set<String> salvo = prefs.getStringSet(PREF_ESCOPO, null);
                if (salvo == null) {
                    Set<String> padrao = new HashSet<String>();
                    padrao.add("Download");
                    return padrao;
                }
                return new HashSet<String>(salvo);
            }

            @Override public String codigoPareamento() {
                SharedPreferences prefs = appContext.getSharedPreferences(
                        PREFS, Context.MODE_PRIVATE);
                String codigo = prefs.getString(PREF_CODIGO, null);
                if (codigo == null || codigo.isEmpty()) {
                    codigo = PonteProtocolo.gerarCodigo(new SecureRandom());
                    prefs.edit().putString(PREF_CODIGO, codigo).apply();
                }
                return codigo;
            }

            @Override public long sessaoRestanteSeg() {
                return Math.max(0,
                        (ateMs - System.currentTimeMillis()) / 1000L);
            }

            @Override public String versao() { return "0.14"; }

            @Override public boolean moverDiretoLigado() {
                return PonteSessao.moverDiretoLigado();
            }

            @Override public PonteProposta.Resultado executarMoverDireto(
                    PonteProposta.Proposta lote) {
                // Um lote por vez, e o histórico é o mesmo do desfazer.
                synchronized (PonteSessao.class) {
                    return PonteProposta.executarMoverDireto(lote, raiz(),
                            escopo(), new File(appContext.getFilesDir(),
                                    "historico.tsv"));
                }
            }

            @Override public boolean guardarPropostaPendente(
                    PonteProposta.Proposta nova) {
                return PonteSessao.guardarPropostaPendente(nova);
            }

            @Override public PonteProposta.Proposta estadoProposta() {
                return PonteSessao.estadoProposta();
            }

            @Override public void propostaChegou() {
                Ouvinte o = ouvinte;
                if (o != null) o.propostaChegou();
            }
        };
    }
}

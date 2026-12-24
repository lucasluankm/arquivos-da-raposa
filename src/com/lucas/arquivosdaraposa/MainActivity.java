package com.lucas.arquivosdaraposa;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.pdf.PdfRenderer;
import android.media.MediaPlayer;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.util.LruCache;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import java.io.ByteArrayOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import android.widget.MediaController;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.VideoView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.text.Collator;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.security.SecureRandom;
import java.util.Set;
import java.util.Base64;

/**
 * Arquivos da Raposa — v0.12 (raiz + escopo + organizar + ponte + quarentena).
 *
 * Por que mudou: o seletor oficial (SAF) da v0.1 bloqueia justamente a
 * raiz do armazenamento e a pasta Download (Android 11+). Então agora o
 * app usa a permissão especial MANAGE_EXTERNAL_STORAGE ("Acesso a todos
 * os arquivos", a chavinha nas configurações) e lista a partir da raiz
 * com java.io.File.
 *
 * ESCOPO CONTROLADO: a chave abre a casa inteira, mas quem decide onde a
 * Ahri poderá agir é o Lucas. O escopo é o conjunto de pastas de primeiro
 * nível autorizadas (padrão: só "Download"), guardado em
 * SharedPreferences. Ele navega e vê tudo no aparelho dele; o selo
 * "autorizada / fora do escopo" marca onde a Ahri poderá mexer nas
 * próximas fatias. Ampliar o escopo (aba Ajustes) exige digital ou
 * credencial do aparelho; reduzir, não.
 *
 * v0.3: o botão "Organizar arquivos" gera uma PROPOSTA (lista com
 * caixinhas) só com arquivos soltos nas pastas autorizadas; nada se move
 * sem o sim do Lucas. Mover nunca sobrescreve (colisão ganha " (1)") e
 * a última leva pode ser desfeita. Continua sem internet e sem ponte.
 *
 * v0.4: tela principal enxuta a pedido do Lucas — o texto do topo roubava
 * o espaço da lista. Cabeçalho numa faixa só, contadores numa linha,
 * explicações morando nos Ajustes ("Sobre o app") e a lista ocupando
 * quase a tela inteira. Caminho tocável volta à raiz, "Atualizar" relê a
 * pasta e, na raiz, cada pasta mostra quantos itens tem dentro.
 *
 * v0.5: a ponte local com a Ahri. Sem relay público e sem workers.dev:
 * o app abre uma portinha HTTP (PonteServidor) só dentro da rede privada
 * do Tailscale do Lucas, só enquanto a sessão estiver ligada (digital +
 * 30 minutos), e cada pedido vem assinado com o código de pareamento
 * (PonteProtocolo). Nesta fatia a ponte é somente leitura: /ping,
 * /escopo e /lista dentro do escopo autorizado.
 *
 * v0.6: proposta pela ponte + quarentena. A Ahri manda uma PROPOSTA
 * (POST /proposta assinado) que espera na aba Revisar com caixinhas —
 * proposta não é ordem, só anda com o sim do Lucas, item a item. A
 * quarentena é a lixeira com volta: pasta oculta na raiz, restaurar
 * num toque, apagar de vez só com digital. Não existe apagar pela
 * ponte: quarentena é o máximo que ela pede.
 *
 * v0.6.1: confiabilidade da ponte. O servidor saiu da tela e mora
 * num serviço em primeiro plano (PonteService + PonteSessao), com
 * notificação discreta e botão Desligar — trocar de app, apagar a
 * tela ou fechar a tela do app não derruba mais a sessão. O loop
 * de aceitar conexões ficou resiliente a tropeços transitórios.
 *
 * v0.7: regra nova do Lucas — mover/renomear a Ahri faz DIRETO, sem
 * revisão (POST /mover), mas só com a chavinha dos Ajustes ligada
 * por ele com digital (padrão desligada). Quarentena continua
 * passando pela revisão, apagar de vez continua pedindo digital.
 *
 * v0.8: visualizador calmo dentro do app — tocar num arquivo abre
 * ele ali mesmo, só pra ler (PDF, texto/Markdown, imagem, Word,
 * CSV, zip, áudio e vídeo), sem propaganda. Detalhes foi pro
 * toque longo, junto com Mandar pra quarentena.
 *
 * v0.9: pastas vazias. Remoção passa pela revisão (regra do Lucas):
 * a proposta da ponte ganha a ação "pasta-vazia" e o Revisar ganha
 * o farejador local "Pastas vazias", os dois com caixinhas. Só sai
 * pasta vazia de verdade (nenhum arquivo na subárvore), e o desfazer
 * recria a estrutura removida.
 *
 * v0.14: pasta de topo não-sistema vazia também sai por proposta
 * (RetroArch, citra-emu — pedido do Lucas); pasta do sistema nunca.
 * Remover topo tira a pasta do escopo salvo, desfazer devolve os
 * dois. Oculto desconhecido dentro bloqueia nomeado no erro;
 * marcador de resíduo (.nomedia/.gitkeep/.keep) sai junto.
 *
 * v0.15: "quarentena-pasta" — a pasta inteira vai pra quarentena
 * como um item só, ocultos e subpastas junto (a RetroArch tinha
 * nand oculta do Azahar que a ponte nem lista). Revisar mostra
 * quantos arquivos e o tamanho antes do sim; restaurar/desfazer
 * devolvem a pasta ao lugar sem sobrescrever e o topo volta ao
 * escopo; apagar de vez continua pedindo digital, agora apagando
 * a árvore guardada inteira.
 *
 * v0.10: visualizador principal. Intent filter ACTION_VIEW faz o app
 * aparecer no "abrir com" de PDF/texto/Markdown/HTML/imagem/áudio/
 * vídeo/Word/CSV/zip/APK vindos de outro app (ex.: anexo do
 * WhatsApp); quem marca "sempre" é o Lucas, quem guarda o padrão é
 * o Android. Arquivo de fora é copiado pro cache interno e aberto
 * no mesmo visualizador calmo; voltar retorna pro app de origem.
 * HTML abre em WebView local sem JavaScript e sem rede. Tocar num
 * .apk oferece instalar delegando pro instalador do sistema via
 * ApkProvider próprio — confirmação é do sistema e do Lucas.
 */
public class MainActivity extends Activity {

    private static final String PREFS = "arquivos_da_raposa";
    private static final String PREF_ESCOPO = "escopo";
    private static final String PREF_ORDEM = "ordem"; // nome | data | tamanho
    private static final String HISTORICO = "historico.tsv";
    private static final String QUARENTENA_META = "quarentena.tsv";
    private static final String PREF_CODIGO = "codigo_pareamento";
    private static final String PREF_ULTIMA_CHECAGEM = "ultima_checagem_atualizacao";
    private static final String PREF_ATUALIZACAO_ADIADA = "atualizacao_adiada_ate";

    // Paleta "Noite das Caudas"
    private static final int BRANCO = Color.parseColor("#EEF4FF");
    private static final int MUTED = Color.parseColor("#A9C2E4");
    private static final int AMBAR = Color.parseColor("#FFD9A0");
    private static final int VERDE = Color.parseColor("#8FE6B6");
    private static final int ESCURO = Color.parseColor("#2A1408");

    /** Um item da listagem (arquivo ou pasta). */
    private static class Item {
        File arquivo;
        String nome;
        long tamanho;
        long modificado;
        boolean pasta;
        int itensDentro = -1; // só na raiz; -1 = não contado
    }

    /** Um movimento proposto pelo organizador (ainda não executado). */
    private static class Proposta {
        File origem;
        String pastaAutorizada; // ex.: "Download"
        String categoria;       // ex.: "PDFs"
        boolean pastaVazia;     // item do farejador de pastas vazias
        String relativo;        // ex.: "Download/CamScanner"
        long tamanho;
        boolean marcado = true;
    }

    /** Um movimento já feito, registrado pra poder desfazer. */
    private static class Movimento {
        String leva;
        long quando;
        File origem;
        File destino;       // null quando pastaVazia
        boolean pastaVazia; // pasta vazia removida; desfazer recria
    }

    private final List<File> pilha = new ArrayList<File>(); // raiz -> ... -> atual
    private final List<Item> itens = new ArrayList<Item>();
    private final List<Item> itensVisiveis = new ArrayList<Item>();
    private final List<Proposta> propostas = new ArrayList<Proposta>();
    private String busca = "";
    private String ordem = "nome";
    private boolean organizando = false;
    private final List<File> pastasTopo = new ArrayList<File>();
    private Set<String> escopo = new HashSet<String>();
    private boolean tinhaAcesso = false;
    private int telaAtual = 0; // 0 Início, 1 Revisar, 2 Quarentena, 3 Ajustes

    private LinearLayout telaInicio;
    private LinearLayout telaRevisar;
    private LinearLayout telaQuarentena;
    private LinearLayout telaAjustes;
    private LinearLayout telaVisualizador;
    private TextView visTitulo;
    private TextView visPagina;
    private FrameLayout visConteudo;
    private boolean visualizadorAberto = false;
    private boolean visDeFora = false; // veio de outro app: voltar fecha
    private WebView webAtual;
    private int visGeracao = 0; // invalida leitura antiga ao trocar/fechar
    private PdfRenderer pdfAtual;
    private ParcelFileDescriptor pdfFd;
    private final Object pdfTrava = new Object();
    private MediaPlayer audioAtual;
    private final Handler visHandler = new Handler(Looper.getMainLooper());
    private Runnable visRelogio;
    // Proposta da Ahri aguardando/decidida (persistida em arquivo interno)
    private PonteProposta.Proposta propostaAhri;
    private LinearLayout cartaoAhri;
    private TextView ahriTitulo;
    private TextView ahriContador;
    private LinearLayout ahriItens;
    private ScrollView ahriRolagem;
    private TextView botaoFazerAhri;
    // Quarentena
    private final List<Quarentena.Registro> quarentenaItens =
            new ArrayList<Quarentena.Registro>();
    private TextView quarentenaStatus;
    private LinearLayout quarentenaVazio;
    private TextView botaoEsvaziarQuarentena;
    private QuarentenaAdapter quarentenaAdapter;
    private TextView caminho;
    private TextView seloEscopo;
    private TextView contadoresLinha;
    private LinearLayout linhaAcoes;
    private LinearLayout linhaBusca;
    private TextView vazio;
    private TextView botaoAcesso;
    private TextView botaoOrganizar;
    private TextView botaoDesfazerInicio;
    private TextView botaoOrdem;
    private EditText campoBusca;
    private TextView revisarStatus;
    private TextView revisarContador;
    private TextView botaoExecutar;
    private TextView botaoPastasVazias;
    private LinearLayout revisarVazio;
    private LinearLayout revisarAcoes;
    private TextView revisarVazioTitulo;
    private TextView revisarVazioTexto;
    private TextView botaoDesfazerRevisar;
    private String resultadoTitulo;
    private String resultadoTexto;
    private TextView seloPonte;
    private TextView ponteStatus;
    private TextView ponteUltimaVisita;
    private String ponteUltimaVisitaTexto = null;
    private TextView ponteCodigo;
    private TextView botaoPonte;
    private Switch interruptorMoverDireto;
    private boolean atualizandoChavinha = false;
    // O estado da ponte (servidor, prazo) mora no PonteSessao, dono
    // é o PonteService — a tela só reflete. Ver v0.6.1.
    private final Handler relogioPonte = new Handler(Looper.getMainLooper());
    private final Runnable ticPonte = new Runnable() {
        @Override public void run() {
            atualizarUiPonte();
            relogioPonte.postDelayed(this, 5000);
        }
    };
    private final PonteSessao.Ouvinte ouvintePonte =
            new PonteSessao.Ouvinte() {
                @Override public void mudou() {
                    runOnUiThread(new Runnable() {
                        @Override public void run() { atualizarUiPonte(); }
                    });
                }
                @Override public void propostaChegou() {
                    propostaAhri = PonteSessao.propostaAtual();
                    MainActivity.this.propostaChegou();
                }
            };
    private ItemAdapter adapter;
    private PastaAdapter pastaAdapter;
    private PropostaAdapter propostaAdapter;
    private final TextView[] abasNav = new TextView[4];
    private LinearLayout cartaoAtualizacaoInicio;
    private LinearLayout cartaoAtualizacaoAjustes;
    private String atualizacaoTag;
    private String atualizacaoUrlApk;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        escopo = lerEscopo();
        ordem = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getString(PREF_ORDEM, "nome");
        pilha.add(raizArmazenamento());
        PonteSessao.init(this);
        PonteSessao.setOuvinte(ouvintePonte);
        propostaAhri = PonteSessao.propostaAtual(); // sobrevive ao fechar
        montarTela();
        pintarNav();
        verificarAtualizacao(false);
        tratarIntentDeFora(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        tratarIntentDeFora(intent);
    }

    @Override
    protected void onDestroy() {
        fecharVisualizador();
        // Fechar a TELA não desliga a ponte (v0.6.1): quem manda é o
        // serviço, até o prazo ou o botão Desligar.
        relogioPonte.removeCallbacks(ticPonte);
        PonteSessao.limparOuvinte(ouvintePonte);
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Estado real da ponte ao voltar pra tela (pode ter ligado,
        // desligado ou recebido proposta com o app em segundo plano).
        PonteSessao.setOuvinte(ouvintePonte);
        propostaAhri = PonteSessao.propostaAtual();
        relogioPonte.removeCallbacks(ticPonte);
        relogioPonte.post(ticPonte);
        pintarNav();
        // Ao voltar das configurações, reverifica e já lista.
        boolean acesso = temAcessoTotal();
        if (acesso != tinhaAcesso || acesso) {
            tinhaAcesso = acesso;
            atualizarInicio();
            if (telaAtual == 3) carregarPastasTopo();
        }
    }

    // ------------------------------------------------------------ acesso

    private File raizArmazenamento() {
        return Environment.getExternalStorageDirectory();
    }

    /** A chavinha "Acesso a todos os arquivos" está ligada? */
    private boolean temAcessoTotal() {
        if (Build.VERSION.SDK_INT >= 30) {
            return Environment.isExternalStorageManager();
        }
        // Antes do Android 11 essa permissão especial não existe;
        // tentamos listar e tratamos o erro se vier.
        return true;
    }

    private void abrirConfiguracaoDeAcesso() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                Intent i = new Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:" + getPackageName()));
                startActivity(i);
                return;
            } catch (Exception ignorado) {
                // cai no plano B abaixo
            }
            try {
                startActivity(new Intent(
                        Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                return;
            } catch (Exception ignorado) {
                // cai no plano C abaixo
            }
        }
        Intent detalhes = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName()));
        startActivity(detalhes);
    }

    // ------------------------------------------------------------ escopo

    private Set<String> lerEscopo() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        Set<String> salvo = prefs.getStringSet(PREF_ESCOPO, null);
        if (salvo == null) {
            // Padrão: só a Download é área autorizada pra Ahri.
            return new HashSet<String>(Arrays.asList("Download"));
        }
        return new HashSet<String>(salvo);
    }

    private void salvarEscopo() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putStringSet(PREF_ESCOPO, new HashSet<String>(escopo)).apply();
    }

    /** O caminho atual está dentro de uma pasta autorizada? */
    /**
     * Pasta de topo removida (v0.14) sai do escopo salvo na hora.
     * Subpasta não mexe no escopo. Chamar só depois do sucesso.
     */
    private synchronized void registrarRemocaoPastaTopo(String relativo) {
        if (PonteProposta.tirarDoEscopoSeTopo(escopo, relativo)) {
            salvarEscopo();
        }
    }

    /** Desfazer remoção de topo: a pasta volta pro escopo salvo. */
    private synchronized void registrarVoltaPastaTopo(File pasta) {
        File pai = pasta.getParentFile();
        if (pai == null) return;
        try {
            if (!pai.getCanonicalPath().equals(
                    raizArmazenamento().getCanonicalPath())) return;
        } catch (Exception e) {
            return;
        }
        if (PonteProposta.pastaDoSistema(pasta.getName())) return;
        if (escopo.add(pasta.getName())) salvarEscopo();
    }

    private boolean dentroDoEscopo(File dir) {
        String raiz = raizArmazenamento().getAbsolutePath();
        String caminhoAtual = dir.getAbsolutePath();
        if (caminhoAtual.equals(raiz)) return false; // a raiz em si, não
        String relativo = caminhoAtual.substring(raiz.length() + 1);
        String primeiro = relativo.split("/")[0];
        return escopo.contains(primeiro);
    }

    private String textoEscopo() {
        if (escopo.isEmpty()) return "nenhuma pasta autorizada";
        List<String> nomes = new ArrayList<String>(escopo);
        Collections.sort(nomes, String.CASE_INSENSITIVE_ORDER);
        StringBuilder sb = new StringBuilder();
        for (String n : nomes) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(n);
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ UI

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable vidro() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.argb(185, 10, 32, 58));
        g.setCornerRadius(dp(18));
        g.setStroke(dp(1), Color.argb(90, 160, 195, 255));
        return g;
    }

    private TextView texto(String s, float sp, int cor, boolean negrito) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(cor);
        if (negrito) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    private LinearLayout cabecalho(String titulo, String sub, TextView[] subOut) {
        LinearLayout cab = new LinearLayout(this);
        cab.setOrientation(LinearLayout.HORIZONTAL);
        cab.setGravity(Gravity.CENTER_VERTICAL);
        ImageView mascara = new ImageView(this);
        mascara.setImageResource(R.drawable.mascara);
        mascara.setScaleType(ImageView.ScaleType.FIT_CENTER);
        cab.addView(mascara, lp(dp(36), dp(34)));
        LinearLayout titulos = new LinearLayout(this);
        titulos.setOrientation(LinearLayout.VERTICAL);
        titulos.setPadding(dp(8), 0, 0, 0);
        TextView tituloView = texto(titulo, 17, BRANCO, true);
        tituloView.setSingleLine(true);
        titulos.addView(tituloView);
        TextView s = texto(sub, 11.5f, MUTED, false);
        titulos.addView(s);
        if (subOut != null) subOut[0] = s;
        cab.addView(titulos);
        return cab;
    }

    private LinearLayout cartao(String titulo, String corpo,
                                TextView[] tituloOut, TextView[] corpoOut) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(vidro());
        card.setPadding(dp(13), dp(10), dp(13), dp(10));
        TextView t = texto(titulo, 14.5f, BRANCO, true);
        TextView c = texto(corpo, 12, MUTED, false);
        card.addView(t);
        card.addView(c);
        if (tituloOut != null) tituloOut[0] = t;
        if (corpoOut != null) corpoOut[0] = c;
        return card;
    }

    private TextView botaoPrincipal(String rotulo) {
        TextView b = texto(rotulo, 14, ESCURO, true);
        b.setGravity(Gravity.CENTER);
        GradientDrawable grad = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Color.parseColor("#F2B879"), Color.parseColor("#E88CA0")});
        grad.setCornerRadius(dp(14));
        b.setBackground(grad);
        b.setPadding(dp(12), dp(10), dp(12), dp(10));
        return b;
    }

    private TextView botaoFantasma(String rotulo) {
        TextView b = texto(rotulo, 12.5f, Color.parseColor("#CFE2FF"), true);
        b.setGravity(Gravity.CENTER);
        GradientDrawable fundo = new GradientDrawable();
        fundo.setCornerRadius(dp(14));
        fundo.setColor(Color.argb(90, 10, 32, 58));
        fundo.setStroke(dp(1), Color.argb(115, 160, 195, 255));
        b.setBackground(fundo);
        b.setPadding(dp(11), dp(9), dp(11), dp(9));
        return b;
    }

    private LinearLayout.LayoutParams margemTopo(int margem) {
        LinearLayout.LayoutParams p = lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(margem);
        return p;
    }

    private void montarTela() {
        FrameLayout raiz = new FrameLayout(this);

        ImageView fundo = new ImageView(this);
        fundo.setImageResource(R.drawable.fundo_caudas);
        fundo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        raiz.addView(fundo, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(14), dp(22), dp(14), dp(4));
        raiz.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        FrameLayout telas = new FrameLayout(this);
        telaInicio = montarInicio();
        telaRevisar = montarRevisar();
        telaQuarentena = montarQuarentena();
        telaAjustes = montarAjustes();
        telaRevisar.setVisibility(View.GONE);
        telaQuarentena.setVisibility(View.GONE);
        telaAjustes.setVisibility(View.GONE);
        telas.addView(telaInicio, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        telas.addView(telaRevisar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        telas.addView(telaQuarentena, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        telas.addView(telaAjustes, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        col.addView(telas, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        col.addView(montarNav());

        // Visualizador por cima de tudo, escondido até tocar num arquivo.
        telaVisualizador = montarVisualizador();
        telaVisualizador.setVisibility(View.GONE);
        raiz.addView(telaVisualizador, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(raiz);
    }

    /**
     * Tela principal enxuta (v0.4): faixa de topo curta e a lista com
     * quase toda a tela. Explicações moram nos Ajustes, não aqui.
     */
    private LinearLayout montarInicio() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        // Faixa única: máscara pequena + título numa linha.
        col.addView(cabecalho("Arquivos da Raposa", "", null));
        cartaoAtualizacaoInicio = montarCartaoAtualizacao();
        col.addView(cartaoAtualizacaoInicio, margemTopo(8));

        // Caminho tocável (volta à raiz) + selo curto de escopo.
        LinearLayout caminhoLinha = new LinearLayout(this);
        caminhoLinha.setOrientation(LinearLayout.HORIZONTAL);
        caminhoLinha.setGravity(Gravity.CENTER_VERTICAL);
        caminho = texto("Raiz", 13, AMBAR, true);
        caminho.setSingleLine(true);
        caminho.setEllipsize(android.text.TextUtils.TruncateAt.START);
        caminho.setPadding(0, dp(5), dp(8), dp(5));
        caminho.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (pilha.size() > 1) {
                    while (pilha.size() > 1) pilha.remove(pilha.size() - 1);
                    limparBusca();
                    carregar();
                }
            }
        });
        caminhoLinha.addView(caminho, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        seloPonte = selo(false);
        seloPonte.setVisibility(View.GONE);
        LinearLayout.LayoutParams ponteLp = lp(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        ponteLp.rightMargin = dp(6);
        caminhoLinha.addView(seloPonte, ponteLp);
        seloEscopo = selo(false);
        caminhoLinha.addView(seloEscopo);
        col.addView(caminhoLinha);

        // Contadores numa linha só.
        contadoresLinha = texto("", 11.5f, MUTED, false);
        contadoresLinha.setSingleLine(true);
        col.addView(contadoresLinha);

        // Botão de liberar acesso (só aparece sem a chavinha ligada)
        botaoAcesso = botaoPrincipal("Liberar acesso a todos os arquivos");
        botaoAcesso.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { abrirConfiguracaoDeAcesso(); }
        });
        col.addView(botaoAcesso, margemTopo(8));

        // Ações numa linha fina: Organizar + Desfazer (se houver) + Atualizar.
        linhaAcoes = new LinearLayout(this);
        linhaAcoes.setOrientation(LinearLayout.HORIZONTAL);
        linhaAcoes.setGravity(Gravity.CENTER_VERTICAL);
        botaoOrganizar = botaoPrincipal("Organizar");
        botaoOrganizar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { abrirRevisar(); }
        });
        linhaAcoes.addView(botaoOrganizar, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        botaoDesfazerInicio = botaoFantasma("Desfazer");
        botaoDesfazerInicio.setVisibility(View.GONE);
        botaoDesfazerInicio.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { desfazerUltima(); }
        });
        LinearLayout.LayoutParams dfLp = lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        dfLp.leftMargin = dp(8);
        linhaAcoes.addView(botaoDesfazerInicio, dfLp);
        TextView botaoAtualizar = botaoFantasma("Atualizar");
        botaoAtualizar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { carregar(); }
        });
        LinearLayout.LayoutParams atLp = lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        atLp.leftMargin = dp(8);
        linhaAcoes.addView(botaoAtualizar, atLp);
        col.addView(linhaAcoes, margemTopo(8));

        // Busca na pasta atual + ordenação, também numa linha fina.
        linhaBusca = new LinearLayout(this);
        linhaBusca.setOrientation(LinearLayout.HORIZONTAL);
        linhaBusca.setGravity(Gravity.CENTER_VERTICAL);
        campoBusca = new EditText(this);
        campoBusca.setHint("Buscar");
        campoBusca.setHintTextColor(MUTED);
        campoBusca.setTextColor(BRANCO);
        campoBusca.setTextSize(13.5f);
        campoBusca.setSingleLine(true);
        campoBusca.setBackground(vidro());
        campoBusca.setPadding(dp(12), dp(7), dp(12), dp(7));
        campoBusca.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) {
                busca = c.toString().trim().toLowerCase(Locale.ROOT);
                aplicarFiltro();
            }
            @Override public void afterTextChanged(Editable e) { }
        });
        linhaBusca.addView(campoBusca, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        botaoOrdem = texto("", 12, AMBAR, true);
        botaoOrdem.setPadding(dp(12), dp(8), dp(2), dp(8));
        botaoOrdem.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ordem = ordem.equals("nome") ? "data"
                        : ordem.equals("data") ? "tamanho" : "nome";
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                        .putString(PREF_ORDEM, ordem).apply();
                pintarOrdem();
                ordenarItens();
                aplicarFiltro();
            }
        });
        pintarOrdem();
        linhaBusca.addView(botaoOrdem);
        col.addView(linhaBusca, margemTopo(6));

        // Lista: todo o resto da tela é dela.
        FrameLayout areaLista = new FrameLayout(this);
        ListView lista = new ListView(this);
        lista.setDivider(null);
        lista.setDividerHeight(dp(6));
        lista.setClipToPadding(false);
        lista.setPadding(0, dp(6), 0, dp(4));
        adapter = new ItemAdapter();
        lista.setAdapter(adapter);
        lista.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(android.widget.AdapterView<?> parent, View view,
                                    int pos, long id) {
                Item it = itensVisiveis.get(pos);
                if (it.pasta) {
                    pilha.add(it.arquivo);
                    limparBusca();
                    carregar();
                } else {
                    abrirVisualizador(it);
                }
            }
        });
        // Toque longo num arquivo: Detalhes / Mandar pra quarentena.
        lista.setOnItemLongClickListener(
                new android.widget.AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(android.widget.AdapterView<?> parent,
                                           View view, int pos, long id) {
                Item it = itensVisiveis.get(pos);
                if (it.pasta) return false; // pastas ficam pra depois
                menuArquivo(it);
                return true;
            }
        });
        areaLista.addView(lista, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        vazio = texto("", 13, MUTED, false);
        vazio.setGravity(Gravity.CENTER);
        vazio.setPadding(dp(16), dp(16), dp(16), dp(16));
        areaLista.addView(vazio, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(areaLista, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        return col;
    }

    /** Atualiza o selo curto ao lado do caminho. */
    private void pintarSelo(String rotulo, boolean autorizada) {
        seloEscopo.setText(rotulo);
        seloEscopo.setTextColor(autorizada ? VERDE : MUTED);
        GradientDrawable fundo = new GradientDrawable();
        fundo.setCornerRadius(dp(999));
        fundo.setColor(Color.argb(70, 10, 32, 58));
        fundo.setStroke(dp(1), autorizada
                ? Color.argb(140, 143, 230, 182)
                : Color.argb(90, 160, 195, 255));
        seloEscopo.setBackground(fundo);
    }

    private void pintarOrdem() {
        if (botaoOrdem == null) return;
        botaoOrdem.setText((ordem.equals("data") ? "Data"
                : ordem.equals("tamanho") ? "Tamanho" : "Nome") + " ▾");
    }

    private void limparBusca() {
        busca = "";
        if (campoBusca != null) campoBusca.setText("");
    }

    private void mostrarDetalhes(Item it) {
        String relativo = caminhoRelativo(it.arquivo);
        boolean dentro = dentroDoEscopo(it.arquivo.getParentFile());
        StringBuilder msg = new StringBuilder();
        msg.append("Tipo: ").append(tipoAmigavel(it)).append("\n");
        msg.append("Tamanho: ").append(formatarTamanho(it.tamanho)).append("\n");
        if (it.modificado > 0) {
            msg.append("Modificado: ").append(new SimpleDateFormat(
                    "dd/MM/yyyy HH:mm", new Locale("pt", "BR"))
                    .format(new Date(it.modificado))).append("\n");
        }
        msg.append("Caminho: ").append(relativo).append("\n");
        msg.append(dentro ? "Dentro do escopo autorizado."
                : "Fora do escopo da Ahri.");
        new AlertDialog.Builder(this)
                .setTitle(it.nome)
                .setMessage(msg.toString())
                .setPositiveButton("Fechar", null)
                .show();
    }

    private String caminhoRelativo(File f) {
        String raiz = raizArmazenamento().getAbsolutePath();
        String caminhoAtual = f.getAbsolutePath();
        if (caminhoAtual.equals(raiz)) return "Armazenamento interno";
        if (caminhoAtual.startsWith(raiz + "/")) {
            return caminhoAtual.substring(raiz.length() + 1);
        }
        return caminhoAtual;
    }

    private LinearLayout montarRevisar() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        col.addView(cabecalho("Revisar", "Confira e aprove", null));

        // Proposta da Ahri no topo, quando houver uma aguardando.
        cartaoAhri = montarCartaoAhri();
        cartaoAhri.setVisibility(View.GONE);
        col.addView(cartaoAhri, margemTopo(8));

        revisarStatus = texto("", 12, MUTED, false);
        revisarStatus.setSingleLine(true);
        col.addView(revisarStatus, margemTopo(6));

        // Dois farejadores locais: arquivos soltos ou pastas vazias.
        LinearLayout farejadores = new LinearLayout(this);
        farejadores.setOrientation(LinearLayout.HORIZONTAL);
        TextView botaoOrganizarLocal = botaoFantasma("Organizar arquivos");
        botaoOrganizarLocal.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { gerarProposta(); }
        });
        farejadores.addView(botaoOrganizarLocal, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        botaoPastasVazias = botaoFantasma("Pastas vazias");
        botaoPastasVazias.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                gerarPropostaPastasVazias();
            }
        });
        LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        pvLp.leftMargin = dp(8);
        farejadores.addView(botaoPastasVazias, pvLp);
        col.addView(farejadores, margemTopo(4));

        // Marcar/desmarcar tudo + contador
        revisarAcoes = new LinearLayout(this);
        revisarAcoes.setOrientation(LinearLayout.HORIZONTAL);
        revisarAcoes.setGravity(Gravity.CENTER_VERTICAL);
        TextView marcar = texto("Marcar tudo", 12.5f, AMBAR, true);
        marcar.setPadding(0, dp(8), dp(14), dp(8));
        marcar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { marcarTodos(true); }
        });
        TextView desmarcar = texto("Desmarcar tudo", 12.5f, AMBAR, true);
        desmarcar.setPadding(0, dp(8), dp(14), dp(8));
        desmarcar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { marcarTodos(false); }
        });
        revisarContador = texto("", 12, MUTED, false);
        revisarContador.setGravity(Gravity.RIGHT);
        revisarAcoes.addView(marcar);
        revisarAcoes.addView(desmarcar);
        revisarAcoes.addView(revisarContador, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(revisarAcoes, margemTopo(4));

        // Estado vazio / resultado, com a máscara de carimbo
        revisarVazio = new LinearLayout(this);
        revisarVazio.setOrientation(LinearLayout.VERTICAL);
        revisarVazio.setGravity(Gravity.CENTER_HORIZONTAL);
        revisarVazio.setBackground(vidro());
        revisarVazio.setPadding(dp(14), dp(12), dp(14), dp(12));
        ImageView mascara = new ImageView(this);
        mascara.setImageResource(R.drawable.mascara);
        mascara.setScaleType(ImageView.ScaleType.FIT_CENTER);
        revisarVazio.addView(mascara, lp(dp(56), dp(52)));
        revisarVazioTitulo = texto("", 15, BRANCO, true);
        revisarVazioTitulo.setGravity(Gravity.CENTER);
        revisarVazioTitulo.setPadding(0, dp(8), 0, 0);
        revisarVazio.addView(revisarVazioTitulo);
        revisarVazioTexto = texto("", 12.5f, MUTED, false);
        revisarVazioTexto.setGravity(Gravity.CENTER);
        revisarVazioTexto.setPadding(0, dp(5), 0, 0);
        revisarVazio.addView(revisarVazioTexto);
        botaoDesfazerRevisar = botaoFantasma("Desfazer última organização");
        botaoDesfazerRevisar.setVisibility(View.GONE);
        botaoDesfazerRevisar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { desfazerUltima(); }
        });
        LinearLayout.LayoutParams dfLp = margemTopo(12);
        revisarVazio.addView(botaoDesfazerRevisar, dfLp);
        col.addView(revisarVazio, margemTopo(8));

        ListView lista = new ListView(this);
        lista.setDivider(null);
        lista.setDividerHeight(dp(8));
        lista.setClipToPadding(false);
        lista.setPadding(0, dp(6), 0, dp(4));
        propostaAdapter = new PropostaAdapter();
        lista.setAdapter(propostaAdapter);
        col.addView(lista, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout botoesRevisar = new LinearLayout(this);
        botoesRevisar.setOrientation(LinearLayout.HORIZONTAL);
        botoesRevisar.setGravity(Gravity.CENTER_VERTICAL);
        botaoExecutar = botaoPrincipal("Organizar os marcados");
        botaoExecutar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { executarProposta(); }
        });
        botoesRevisar.addView(botaoExecutar, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView agoraNao = botaoFantasma("Agora não");
        agoraNao.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { mostrarTela(0); }
        });
        LinearLayout.LayoutParams anLp = lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        anLp.leftMargin = dp(8);
        botoesRevisar.addView(agoraNao, anLp);
        col.addView(botoesRevisar, margemTopo(6));

        return col;
    }


    /** Cartão "Proposta da Ahri": título, caixinhas e os dois botões. */
    private LinearLayout montarCartaoAhri() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(vidro());
        card.setPadding(dp(13), dp(10), dp(13), dp(10));
        card.addView(texto("Proposta da Ahri", 14.5f, BRANCO, true));
        ahriTitulo = texto("", 12, MUTED, false);
        ahriTitulo.setPadding(0, dp(2), 0, 0);
        card.addView(ahriTitulo);

        LinearLayout acoes = new LinearLayout(this);
        acoes.setOrientation(LinearLayout.HORIZONTAL);
        acoes.setGravity(Gravity.CENTER_VERTICAL);
        TextView marcar = texto("Marcar tudo", 12.5f, AMBAR, true);
        marcar.setPadding(0, dp(8), dp(14), dp(8));
        marcar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { marcarTodosAhri(true); }
        });
        TextView desmarcar = texto("Desmarcar tudo", 12.5f, AMBAR, true);
        desmarcar.setPadding(0, dp(8), dp(14), dp(8));
        desmarcar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { marcarTodosAhri(false); }
        });
        ahriContador = texto("", 12, MUTED, false);
        ahriContador.setGravity(Gravity.RIGHT);
        acoes.addView(marcar);
        acoes.addView(desmarcar);
        acoes.addView(ahriContador, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(acoes);

        // Itens roláveis dentro do cartão (proposta pode ter até 200).
        ahriRolagem = new ScrollView(this);
        ahriItens = new LinearLayout(this);
        ahriItens.setOrientation(LinearLayout.VERTICAL);
        ahriRolagem.addView(ahriItens);
        card.addView(ahriRolagem, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout botoes = new LinearLayout(this);
        botoes.setOrientation(LinearLayout.HORIZONTAL);
        botoes.setGravity(Gravity.CENTER_VERTICAL);
        botaoFazerAhri = botaoPrincipal("Fazer os marcados");
        botaoFazerAhri.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { executarPropostaAhri(); }
        });
        botoes.addView(botaoFazerAhri, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView recusar = botaoFantasma("Recusar proposta");
        recusar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmarRecusarAhri(); }
        });
        LinearLayout.LayoutParams recusarLp = lp(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        recusarLp.leftMargin = dp(8);
        botoes.addView(recusar, recusarLp);
        card.addView(botoes, margemTopo(8));
        return card;
    }

    /** Repinta o cartão da Ahri conforme a proposta aguardando. */
    private void atualizarCartaoAhri() {
        if (cartaoAhri == null) return;
        boolean aguardando = propostaAhri != null && propostaAhri.aguardando();
        cartaoAhri.setVisibility(aguardando ? View.VISIBLE : View.GONE);
        if (!aguardando) return;
        ahriTitulo.setText(propostaAhri.titulo);
        ahriItens.removeAllViews();
        for (final PonteProposta.Item item : propostaAhri.itens) {
            LinearLayout linha = new LinearLayout(this);
            linha.setOrientation(LinearLayout.HORIZONTAL);
            linha.setGravity(Gravity.CENTER_VERTICAL);
            linha.setPadding(0, dp(4), 0, dp(4));
            final CheckBox caixa = new CheckBox(this);
            caixa.setChecked(item.marcado);
            caixa.setOnCheckedChangeListener(
                    new CompoundButton.OnCheckedChangeListener() {
                        @Override
                        public void onCheckedChanged(CompoundButton botao,
                                                     boolean ligado) {
                            item.marcado = ligado;
                            atualizarBotoesAhri();
                        }
                    });
            linha.addView(caixa);
            LinearLayout textos = new LinearLayout(this);
            textos.setOrientation(LinearLayout.VERTICAL);
            File origem = new File(raizArmazenamento(), item.de);
            TextView nome = texto(origem.getName(), 13, BRANCO, true);
            nome.setSingleLine(true);
            nome.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            textos.addView(nome);
            if ("pasta-vazia".equals(item.acao)) {
                nome.setText("Pasta vazia: " + item.de);
                textos.addView(texto(item.de + " → Remover",
                        11, MUTED, false));
            } else if ("quarentena-pasta".equals(item.acao)) {
                PonteProposta.ResumoPasta resumo =
                        PonteProposta.resumoPasta(origem);
                nome.setText("Pasta inteira: " + item.de + " ("
                        + resumo.arquivos
                        + (resumo.arquivos == 1 ? " arquivo, " : " arquivos, ")
                        + formatarTamanho(resumo.tamanho) + ")");
                textos.addView(texto(item.de + " → Quarentena",
                        11, MUTED, false));
            } else {
                String destino = "quarentena".equals(item.acao)
                        ? "Quarentena" : item.para;
                textos.addView(texto(item.de + " → " + destino,
                        11, MUTED, false));
            }
            linha.addView(textos, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            ahriItens.addView(linha);
        }
        // Cartão não rouba a tela: lista longa rola dentro dele.
        ahriRolagem.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                propostaAhri.itens.size() > 6
                        ? dp(260) : ViewGroup.LayoutParams.WRAP_CONTENT));
        atualizarBotoesAhri();
    }

    private int contarMarcadosAhri() {
        int n = 0;
        if (propostaAhri != null) {
            for (PonteProposta.Item item : propostaAhri.itens) {
                if (item.marcado) n++;
            }
        }
        return n;
    }

    private void atualizarBotoesAhri() {
        if (botaoFazerAhri == null || propostaAhri == null) return;
        int marcados = contarMarcadosAhri();
        ahriContador.setText(marcados + " de " + propostaAhri.itens.size()
                + " marcados");
        botaoFazerAhri.setText(organizando ? "Fazendo…"
                : "Fazer os " + marcados + " marcados");
        botaoFazerAhri.setEnabled(!organizando && marcados > 0);
        botaoFazerAhri.setAlpha(!organizando && marcados > 0 ? 1f : 0.55f);
    }

    private void marcarTodosAhri(boolean marcar) {
        if (propostaAhri == null) return;
        for (PonteProposta.Item item : propostaAhri.itens) {
            item.marcado = marcar;
        }
        atualizarCartaoAhri();
    }

    /** Aba Quarentena: a lixeira com volta. */
    private LinearLayout montarQuarentena() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(cabecalho("Quarentena", "Nada apagado de vez ainda", null));
        quarentenaStatus = texto("", 12, MUTED, false);
        col.addView(quarentenaStatus, margemTopo(6));

        quarentenaVazio = new LinearLayout(this);
        quarentenaVazio.setOrientation(LinearLayout.VERTICAL);
        quarentenaVazio.setGravity(Gravity.CENTER_HORIZONTAL);
        quarentenaVazio.setBackground(vidro());
        quarentenaVazio.setPadding(dp(14), dp(12), dp(14), dp(12));
        ImageView mascara = new ImageView(this);
        mascara.setImageResource(R.drawable.mascara);
        mascara.setScaleType(ImageView.ScaleType.FIT_CENTER);
        quarentenaVazio.addView(mascara, lp(dp(56), dp(52)));
        TextView vazioTitulo = texto("Nada na quarentena", 15, BRANCO, true);
        vazioTitulo.setGravity(Gravity.CENTER);
        vazioTitulo.setPadding(0, dp(8), 0, 0);
        quarentenaVazio.addView(vazioTitulo);
        TextView vazioTexto = texto(
                "Arquivos mandados pra cá esperam sua decisão: "
                + "restaurar num toque, apagar só com sua digital.",
                12.5f, MUTED, false);
        vazioTexto.setGravity(Gravity.CENTER);
        vazioTexto.setPadding(0, dp(5), 0, 0);
        quarentenaVazio.addView(vazioTexto);
        col.addView(quarentenaVazio, margemTopo(8));

        ListView lista = new ListView(this);
        lista.setDivider(null);
        lista.setDividerHeight(dp(8));
        lista.setClipToPadding(false);
        lista.setPadding(0, dp(6), 0, dp(4));
        quarentenaAdapter = new QuarentenaAdapter();
        lista.setAdapter(quarentenaAdapter);
        col.addView(lista, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        botaoEsvaziarQuarentena = botaoFantasma("Esvaziar quarentena");
        botaoEsvaziarQuarentena.setVisibility(View.GONE);
        botaoEsvaziarQuarentena.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmarEsvaziarQuarentena(); }
        });
        col.addView(botaoEsvaziarQuarentena, margemTopo(6));
        return col;
    }

    /** Menu do toque longo num arquivo do Início. */
    private void menuArquivo(final Item it) {
        new AlertDialog.Builder(this)
                .setTitle(it.nome)
                .setItems(new String[]{"Visualizar", "Detalhes", "Mandar pra quarentena"},
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int qual) {
                                if (qual == 0) abrirVisualizador(it);
                                else if (qual == 1) mostrarDetalhes(it);
                                else confirmarQuarentenaLocal(it);
                            }
                        })
                .show();
    }

    private LinearLayout montarAjustes() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        col.addView(cabecalho("Ajustes", "Ponte e escopo: ampliar pede digital", null));
        col.addView(montarCartaoPonte(), margemTopo(8));
        cartaoAtualizacaoAjustes = montarCartaoAtualizacao();
        col.addView(cartaoAtualizacaoAjustes, margemTopo(8));
        TextView verificar = botaoFantasma("Verificar atualização");
        verificar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                verificarAtualizacao(true);
            }
        });
        col.addView(verificar, margemTopo(8));

        ListView lista = new ListView(this);
        lista.setDivider(null);
        lista.setDividerHeight(dp(8));
        lista.setClipToPadding(false);
        lista.setPadding(0, dp(8), 0, dp(4));
        pastaAdapter = new PastaAdapter();
        // Explicações moram aqui, no fim da lista — fora da tela principal.
        LinearLayout sobre = cartao("Sobre o app",
                "Você navega em tudo desde a raiz; o organizador só age nas "
                + "pastas autorizadas (o escopo), sempre com lista e seu sim "
                + "antes de mover. Nunca sobrescreve nem apaga, e a última "
                + "organização pode ser desfeita. A ponte com a Ahri é local: "
                + "só dentro da sua rede do Tailscale, só com a sessão ligada "
                + "pela sua digital. Ela lê a lista das pastas autorizadas e "
                + "manda propostas pra aba Revisar — proposta não é ordem, "
                + "só anda com seu sim nas caixinhas. Se você ligar a "
                + "chavinha \"mover/renomear sem revisão\" (pede digital), "
                + "mover e renomear ela faz direto, com desfazer valendo; "
                + "quarentena, quarentena de pasta inteira e remover "
                + "pasta vazia continuam revisando. Apagar arquivo de vez não "
                + "existe na ponte: o máximo é a quarentena, e esvaziar "
                + "ela pede sua digital. Com a ponte ligada aparece uma "
                + "notificação discreta — é o trato com o Android pra "
                + "sessão sobreviver a trocar de app ou apagar a tela; "
                + "por ela também dá pra desligar a ponte. "
                + "Tocar num arquivo abre ele aqui dentro, só pra ler "
                + "(PDF, texto, Markdown, imagem, Word, CSV, zip, "
                + "áudio, vídeo e HTML), sem propaganda; detalhes e "
                + "quarentena ficam no toque longo. Tocar num .apk "
                + "oferece instalar pelo instalador do sistema. "
                + "Pra este app virar o visualizador principal: "
                + "ao abrir um arquivo em outro app (ex.: PDF no "
                + "WhatsApp), escolha Arquivos da Raposa e marque "
                + "\"sempre\" — uma vez por tipo de arquivo. Quem "
                + "guarda esse padrão é o Android; pra desfazer, "
                + "Configurações do Android > Aplicativos > "
                + "Arquivos da Raposa > Abrir por padrão > Limpar "
                + "padrões.",
                null, null);
        LinearLayout.LayoutParams sobreLp = lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        sobreLp.topMargin = dp(8);
        sobre.setLayoutParams(sobreLp);
        lista.addFooterView(sobre);
        lista.setAdapter(pastaAdapter);
        col.addView(lista, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView autorizarTodas = botaoFantasma("Autorizar todas as pastas");
        autorizarTodas.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { autorizarTodas(); }
        });
        col.addView(autorizarTodas, margemTopo(8));

        return col;
    }

    private LinearLayout montarNav() {
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams navLp = lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        navLp.topMargin = dp(4);
        nav.setLayoutParams(navLp);
        String[] abas = {"Início", "Revisar", "Quarentena", "Ajustes"};
        for (int i = 0; i < abas.length; i++) {
            final int indice = i;
            TextView aba = texto(abas[i], 11.5f, MUTED, false);
            aba.setGravity(Gravity.CENTER);
            aba.setPadding(0, dp(6), 0, dp(5));
            aba.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (indice == 0) mostrarTela(0);
                    else if (indice == 1) abrirRevisar();
                    else if (indice == 2) mostrarTela(2);
                    else mostrarTela(3);
                }
            });
            abasNav[i] = aba;
            nav.addView(aba, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        pintarNav();
        return nav;
    }

    private void pintarNav() {
        String[] rotulos = {"Início", "Revisar", "Quarentena", "Ajustes"};
        for (int i = 0; i < abasNav.length; i++) {
            if (abasNav[i] == null) continue;
            boolean ativa = i == telaAtual;
            // Selo discreto: proposta da Ahri esperando decisão.
            String rotulo = rotulos[i];
            if (i == 1 && propostaAhri != null && propostaAhri.aguardando()) {
                rotulo = "Revisar •";
            }
            abasNav[i].setText(rotulo);
            abasNav[i].setTextColor(ativa ? AMBAR : MUTED);
            abasNav[i].setTypeface(ativa ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
    }

    private void mostrarTela(int tela) {
        telaAtual = tela;
        telaInicio.setVisibility(tela == 0 ? View.VISIBLE : View.GONE);
        telaRevisar.setVisibility(tela == 1 ? View.VISIBLE : View.GONE);
        telaQuarentena.setVisibility(tela == 2 ? View.VISIBLE : View.GONE);
        telaAjustes.setVisibility(tela == 3 ? View.VISIBLE : View.GONE);
        pintarNav();
        if (tela == 3) { atualizarUiPonte(); carregarPastasTopo(); }
        else if (tela == 2) carregarQuarentena();
        else if (tela == 0) atualizarInicio();
    }

    // ------------------------------------------------------------ listagem

    private void atualizarInicio() {
        if (!temAcessoTotal()) {
            caminho.setText("Acesso não liberado");
            pintarSelo("sem acesso", false);
            contadoresLinha.setText("");
            botaoAcesso.setVisibility(View.VISIBLE);
            linhaAcoes.setVisibility(View.GONE);
            linhaBusca.setVisibility(View.GONE);
            itens.clear();
            itensVisiveis.clear();
            adapter.notifyDataSetChanged();
            vazio.setText("Ligue a chavinha nas configurações.");
            vazio.setVisibility(View.VISIBLE);
            return;
        }
        botaoAcesso.setVisibility(View.GONE);
        linhaAcoes.setVisibility(View.VISIBLE);
        linhaBusca.setVisibility(View.VISIBLE);
        botaoDesfazerInicio.setVisibility(
                temUltimaLeva() ? View.VISIBLE : View.GONE);
        carregar();
    }

    /** Pastas primeiro; dentro de cada grupo, o critério escolhido. */
    private void ordenarItens() {
        final Collator colator = Collator.getInstance(new Locale("pt", "BR"));
        Collections.sort(itens, new Comparator<Item>() {
            @Override public int compare(Item a, Item b) {
                if (a.pasta != b.pasta) return a.pasta ? -1 : 1;
                if (ordem.equals("data") && a.modificado != b.modificado) {
                    return a.modificado > b.modificado ? -1 : 1;
                }
                if (ordem.equals("tamanho") && a.tamanho != b.tamanho) {
                    return a.tamanho > b.tamanho ? -1 : 1;
                }
                return colator.compare(a.nome, b.nome);
            }
        });
    }

    private void aplicarFiltro() {
        itensVisiveis.clear();
        for (Item it : itens) {
            if (busca.isEmpty()
                    || it.nome.toLowerCase(Locale.ROOT).contains(busca)) {
                itensVisiveis.add(it);
            }
        }
        adapter.notifyDataSetChanged();
        if (temAcessoTotal() && itensVisiveis.isEmpty() && !busca.isEmpty()) {
            vazio.setText("Nada com esse nome nesta pasta.");
            vazio.setVisibility(View.VISIBLE);
        } else if (!itensVisiveis.isEmpty()) {
            vazio.setVisibility(View.GONE);
        }
    }

    private void carregar() {
        if (!temAcessoTotal()) { atualizarInicio(); return; }
        final File atual = pilha.get(pilha.size() - 1);
        final boolean naRaiz = pilha.size() == 1;
        vazio.setText("Farejando a pasta…");
        vazio.setVisibility(View.VISIBLE);
        new Thread(new Runnable() {
            @Override public void run() {
                final List<Item> resultado = new ArrayList<Item>();
                String erro = null;
                File[] filhos = atual.listFiles();
                if (filhos == null) {
                    erro = "sem acesso";
                } else {
                    for (File f : filhos) {
                        if (f.getName().startsWith(".")) continue; // ocultos, não
                        Item it = new Item();
                        it.arquivo = f;
                        it.nome = f.getName();
                        it.pasta = f.isDirectory();
                        it.tamanho = it.pasta ? 0 : f.length();
                        if (it.pasta && naRaiz) {
                            // Na raiz, quantos itens tem dentro (sem
                            // recursão; só nomes, pra não travar).
                            String[] dentro = f.list();
                            if (dentro != null) {
                                int n = 0;
                                for (String nome : dentro) {
                                    if (!nome.startsWith(".")) n++;
                                }
                                it.itensDentro = n;
                            }
                        }
                        it.modificado = f.lastModified();
                        resultado.add(it);
                    }
                }
                final String erroFinal = erro;
                runOnUiThread(new Runnable() {
                    @Override public void run() { mostrar(resultado, erroFinal); }
                });
            }
        }).start();
    }

    private void mostrar(List<Item> resultado, String erro) {
        File atual = pilha.get(pilha.size() - 1);
        boolean naRaiz = pilha.size() == 1;

        itens.clear();
        itens.addAll(resultado);
        ordenarItens();
        aplicarFiltro();
        botaoDesfazerInicio.setVisibility(
                temUltimaLeva() ? View.VISIBLE : View.GONE);

        int arquivos = 0, pastas = 0;
        long total = 0;
        for (Item it : resultado) {
            if (it.pasta) pastas++;
            else { arquivos++; total += it.tamanho; }
        }
        if (erro != null) {
            contadoresLinha.setText("Não consegui ler esta pasta");
        } else if (resultado.isEmpty()) {
            contadoresLinha.setText("Pasta vazia");
        } else {
            contadoresLinha.setText(pastas + (pastas == 1 ? " pasta" : " pastas")
                    + " · " + arquivos + (arquivos == 1 ? " arquivo" : " arquivos")
                    + " · " + formatarTamanho(total));
        }

        // Caminho tocável: "Raiz" ou "Download › PDFs" (tocar volta à raiz).
        if (naRaiz) {
            caminho.setText("Raiz");
            pintarSelo(escopo.isEmpty() ? "escopo vazio"
                    : "escopo: " + escopo.size()
                            + (escopo.size() == 1 ? " pasta" : " pastas"),
                    !escopo.isEmpty());
        } else {
            StringBuilder caminhoTxt = new StringBuilder();
            for (int i = 1; i < pilha.size(); i++) {
                if (caminhoTxt.length() > 0) caminhoTxt.append("  ›  ");
                caminhoTxt.append(pilha.get(i).getName());
            }
            caminho.setText("⌂ " + caminhoTxt.toString());
            boolean dentro = dentroDoEscopo(atual);
            pintarSelo(dentro ? "autorizada" : "fora do escopo", dentro);
        }

        if (erro != null) {
            vazio.setText("Pasta protegida pelo Android. Volte e tente outra.");
            vazio.setVisibility(View.VISIBLE);
        } else if (resultado.isEmpty()) {
            vazio.setText("Nada aqui por enquanto.");
            vazio.setVisibility(View.VISIBLE);
        } else {
            vazio.setVisibility(View.GONE);
        }
        if (!busca.isEmpty() && itensVisiveis.isEmpty()) {
            vazio.setText("Nada com esse nome nesta pasta.");
            vazio.setVisibility(View.VISIBLE);
        }
        atualizarUiPonte();
    }

    @Override
    public void onBackPressed() {
        if (visualizadorAberto) {
            fecharVisualizador();
        } else if (telaAtual != 0) {
            mostrarTela(0);
        } else if (pilha.size() > 1) {
            pilha.remove(pilha.size() - 1);
            limparBusca();
            carregar();
        } else {
            super.onBackPressed();
        }
    }

    // ------------------------------------------------------ visualizador

    /**
     * Visualizador calmo (v0.8): tocar num arquivo abre ele aqui
     * mesmo, só pra ler — PDF, texto/Markdown, imagem, Word, CSV,
     * zip, áudio e vídeo, sem propaganda e sem sair do app. Nada
     * edita nem salva. Detalhes continua no toque longo.
     */
    private LinearLayout montarVisualizador() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(Color.parseColor("#071426"));
        col.setPadding(dp(14), dp(22), dp(14), dp(10));

        LinearLayout topo = new LinearLayout(this);
        topo.setOrientation(LinearLayout.HORIZONTAL);
        topo.setGravity(Gravity.CENTER_VERTICAL);
        TextView voltar = texto("‹ Voltar", 14, AMBAR, true);
        voltar.setPadding(0, dp(8), dp(12), dp(8));
        voltar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { fecharVisualizador(); }
        });
        topo.addView(voltar);
        visTitulo = texto("", 14.5f, BRANCO, true);
        visTitulo.setSingleLine(true);
        visTitulo.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        topo.addView(visTitulo, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        visPagina = texto("", 12, MUTED, false);
        topo.addView(visPagina);
        col.addView(topo);

        visConteudo = new FrameLayout(this);
        col.addView(visConteudo, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return col;
    }

    private void abrirVisualizador(Item it) {
        abrirVisualizador(it, Visualizador.tipoDoArquivo(it.nome));
    }

    private void abrirVisualizador(Item it, int tipo) {
        if (tipo == Visualizador.TIPO_APK) {
            oferecerInstalar(it);
            return;
        }
        if (tipo == Visualizador.TIPO_NENHUM) {
            Toast.makeText(this,
                    "Ainda não sei mostrar esse tipo aqui dentro.",
                    Toast.LENGTH_SHORT).show();
            mostrarDetalhes(it);
            return;
        }
        liberarRecursosVis();
        final int geracao = ++visGeracao;
        visualizadorAberto = true;
        visTitulo.setText(it.nome);
        visPagina.setText("");
        visConteudo.removeAllViews();
        TextView carregando = texto("Abrindo…", 13, MUTED, false);
        carregando.setGravity(Gravity.CENTER);
        visConteudo.addView(carregando, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        telaVisualizador.setVisibility(View.VISIBLE);

        try {
            switch (tipo) {
                case Visualizador.TIPO_PDF:
                    abrirPdf(it.arquivo, geracao);
                    break;
                case Visualizador.TIPO_IMAGEM:
                    abrirImagem(it.arquivo, geracao);
                    break;
                case Visualizador.TIPO_AUDIO:
                    abrirAudio(it, geracao);
                    break;
                case Visualizador.TIPO_VIDEO:
                    abrirVideo(it, geracao);
                    break;
                case Visualizador.TIPO_HTML:
                    abrirHtml(it, geracao);
                    break;
                default:
                    abrirLeitura(it, tipo, geracao);
                    break;
            }
        } catch (Exception e) {
            erroVisualizador("Não consegui abrir esse arquivo. "
                    + "Ele continua guardadinho onde estava.");
        }
    }

    private void fecharVisualizador() {
        visualizadorAberto = false;
        if (visDeFora) {
            // Veio de outro app: voltar é retornar pra ele.
            visDeFora = false;
            liberarRecursosVis();
            finish();
            return;
        }
        visGeracao++;
        liberarRecursosVis();
        if (telaVisualizador != null) {
            telaVisualizador.setVisibility(View.GONE);
        }
        if (visConteudo != null) visConteudo.removeAllViews();
    }

    private void liberarRecursosVis() {
        if (visRelogio != null) visHandler.removeCallbacks(visRelogio);
        if (webAtual != null) {
            try {
                webAtual.stopLoading();
                webAtual.destroy();
            } catch (Exception ignorado) { }
            webAtual = null;
        }
        if (audioAtual != null) {
            try { audioAtual.stop(); } catch (Exception ignorado) { }
            try { audioAtual.release(); } catch (Exception ignorado) { }
            audioAtual = null;
        }
        synchronized (pdfTrava) {
            if (pdfAtual != null) {
                try { pdfAtual.close(); } catch (Exception ignorado) { }
                pdfAtual = null;
            }
            if (pdfFd != null) {
                try { pdfFd.close(); } catch (Exception ignorado) { }
                pdfFd = null;
            }
        }
    }

    private boolean visVivo(int geracao) {
        return visualizadorAberto && geracao == visGeracao;
    }


    // ---- v0.10: abrir de fora, HTML local e instalar APK ----

    /**
     * Chegou um ACTION_VIEW de outro app (ex.: PDF no WhatsApp)?
     * Copia o arquivo pro cache interno em thread de fundo e abre
     * no visualizador de sempre. Intent estranho vira tela calma,
     * nunca crash. Voltar fecha e retorna pro app de origem.
     */
    private void tratarIntentDeFora(Intent intent) {
        try {
            if (intent == null
                    || !Intent.ACTION_VIEW.equals(intent.getAction())) return;
            final Uri uri = intent.getData();
            if (uri == null) return;
            // Nosso próprio provider voltando pra cá (v0.13): é o
            // loop do instalador — resolve pro arquivo real do
            // armazenamento e oferece instalar, sem cópia no cache.
            if (ApkProvider.AUTORIDADE.equals(uri.getAuthority())) {
                File alvo = Environment.getExternalStorageDirectory();
                for (String parte : uri.getPathSegments()) {
                    alvo = new File(alvo, parte);
                }
                if (Instalador.dentroDaRaiz(
                        Environment.getExternalStorageDirectory(), alvo)
                        && alvo.isFile()) {
                    Item it = new Item();
                    it.arquivo = alvo;
                    it.nome = alvo.getName();
                    it.tamanho = alvo.length();
                    it.modificado = alvo.lastModified();
                    it.pasta = false;
                    oferecerInstalar(it);
                }
                return;
            }
            final String mime = intent.getType();
            visDeFora = true;
            new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        String nome = nomeDeExibicao(uri);
                        String seguro = Visualizador.nomeSeguroCache(nome, mime);
                        File dir = new File(getCacheDir(), "de-fora");
                        if (!dir.exists()) dir.mkdirs();
                        // Cache de visita: limpa cópias antigas.
                        File[] velhos = dir.listFiles();
                        if (velhos != null) {
                            for (File v : velhos) v.delete();
                        }
                        File copia = new File(dir, seguro);
                        copiarUriParaArquivo(uri, copia);
                        final Item it = new Item();
                        it.arquivo = copia;
                        it.nome = seguro;
                        it.tamanho = copia.length();
                        it.modificado = copia.lastModified();
                        it.pasta = false;
                        final int tipo = Visualizador.tipoDoMime(mime, seguro);
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                if (tipo == Visualizador.TIPO_NENHUM) {
                                    visDeFora = false;
                                    Toast.makeText(MainActivity.this,
                                            "Ainda não sei mostrar esse tipo aqui dentro.",
                                            Toast.LENGTH_LONG).show();
                                    finish();
                                    return;
                                }
                                abrirVisualizador(it, tipo);
                            }
                        });
                    } catch (final Exception e) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                // Tela calma com a máscara, sem crash.
                                visualizadorAberto = true;
                                visTitulo.setText("Arquivo de outro app");
                                visPagina.setText("");
                                telaVisualizador.setVisibility(View.VISIBLE);
                                erroVisualizador("Não consegui abrir esse "
                                        + "arquivo que veio de outro app. "
                                        + "Ele continua guardadinho lá.");
                            }
                        });
                    }
                }
            }, "abrir-de-fora").start();
        } catch (Exception ignorado) {
            // Intent estranho não derruba o app.
        }
    }

    private String nomeDeExibicao(Uri uri) {
        try {
            android.database.Cursor c = getContentResolver().query(
                    uri, new String[]{OpenableColumns.DISPLAY_NAME},
                    null, null, null);
            if (c != null) {
                try {
                    if (c.moveToFirst()) {
                        String nome = c.getString(0);
                        if (nome != null && !nome.trim().isEmpty()) return nome;
                    }
                } finally {
                    c.close();
                }
            }
        } catch (Exception ignorado) { }
        String ultimo = uri.getLastPathSegment();
        return ultimo != null ? ultimo : "arquivo";
    }

    private void copiarUriParaArquivo(Uri uri, File destino)
            throws Exception {
        InputStream in = getContentResolver().openInputStream(uri);
        if (in == null) throw new Exception("sem leitura");
        try {
            FileOutputStream out = new FileOutputStream(destino);
            try {
                byte[] pedaco = new byte[16384];
                int lidos;
                while ((lidos = in.read(pedaco)) != -1) {
                    out.write(pedaco, 0, lidos);
                }
            } finally {
                out.close();
            }
        } finally {
            in.close();
        }
    }

    /**
     * HTML local (ex.: relatório AIDA64) em WebView trancada:
     * JavaScript desligado, rede bloqueada, zoom ligado. Só o
     * arquivo, nada de fora entra.
     */
    private void abrirHtml(Item it, final int geracao) {
        WebView web = new WebView(this);
        webAtual = web;
        WebSettings cfg = web.getSettings();
        cfg.setJavaScriptEnabled(false);
        cfg.setAllowFileAccess(true);
        cfg.setAllowContentAccess(false);
        cfg.setBuiltInZoomControls(true);
        cfg.setDisplayZoomControls(false);
        cfg.setSupportZoom(true);
        cfg.setLoadWithOverviewMode(true);
        cfg.setUseWideViewPort(true);
        web.setBackgroundColor(Color.parseColor("#071426"));
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(
                    WebView view, WebResourceRequest pedido) {
                // Link nenhum sai daqui: leitura local e só.
                return true;
            }
            @Override
            public WebResourceResponse shouldInterceptRequest(
                    WebView view, WebResourceRequest pedido) {
                String esquema = pedido.getUrl().getScheme();
                if ("http".equals(esquema) || "https".equals(esquema)) {
                    return new WebResourceResponse(
                            "text/plain", "utf-8",
                            new java.io.ByteArrayInputStream(new byte[0]));
                }
                return null;
            }
        });
        mostrarConteudoVis(web);
        web.loadUrl(Uri.fromFile(it.arquivo).toString());
    }

    /**
     * Tocar num .apk oferece instalar — delegando pro instalador
     * do sistema, que pede a confirmação dele e do Lucas. Nada
     * silencioso. Se o Android ainda não permite instalar a partir
     * deste app, guia pra chavinha certa nas configurações.
     */
    private void oferecerInstalar(final Item it) {
        new AlertDialog.Builder(this)
                .setTitle(it.nome)
                .setMessage("Quer instalar este aplicativo? Quem "
                        + "confirma é o instalador do sistema — "
                        + "nada é instalado sem o seu sim lá.")
                .setPositiveButton("Instalar",
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int q) {
                                instalarApk(it);
                            }
                        })
                .setNegativeButton("Agora não", null)
                .show();
    }

// ---- v0.11: aviso de atualização (só aparece se houver) ----

    private LinearLayout montarCartaoAtualizacao() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(vidro());
        card.setPadding(dp(13), dp(10), dp(13), dp(10));
        card.setVisibility(View.GONE);
        TextView titulo = texto("Atualização disponível", 14.5f, BRANCO, true);
        titulo.setTag("titulo");
        card.addView(titulo);
        LinearLayout botoes = new LinearLayout(this);
        botoes.setOrientation(LinearLayout.HORIZONTAL);
        TextView baixar = botaoPrincipal("Baixar");
        baixar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { baixarAtualizacao(); }
        });
        botoes.addView(baixar, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView depois = botaoFantasma("Depois");
        LinearLayout.LayoutParams depoisLp = lp(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        depoisLp.leftMargin = dp(8);
        depois.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                        .putLong(PREF_ATUALIZACAO_ADIADA,
                                System.currentTimeMillis()
                                        + 24L * 60 * 60 * 1000)
                        .apply();
                esconderCartaoAtualizacao();
            }
        });
        botoes.addView(depois, depoisLp);
        card.addView(botoes, margemTopo(8));
        return card;
    }

    private void esconderCartaoAtualizacao() {
        if (cartaoAtualizacaoInicio != null) {
            cartaoAtualizacaoInicio.setVisibility(View.GONE);
        }
        if (cartaoAtualizacaoAjustes != null) {
            cartaoAtualizacaoAjustes.setVisibility(View.GONE);
        }
    }

    private void mostrarCartaoAtualizacao(String tag) {
        String rotulo = "Atualização disponível: " + tag;
        LinearLayout[] cartoes = {cartaoAtualizacaoInicio,
                cartaoAtualizacaoAjustes};
        for (LinearLayout card : cartoes) {
            if (card == null) continue;
            TextView titulo = (TextView) card.findViewWithTag("titulo");
            if (titulo != null) titulo.setText(rotulo);
            card.setVisibility(View.VISIBLE);
        }
    }

    /**
     * Checa a release mais recente no GitHub. Automática: no
     * máximo 1x por dia e totalmente silenciosa se não houver
     * novidade. Manual (botão nos Ajustes): responde discretamente.
     */
    private void verificarAtualizacao(final boolean manual) {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        long agora = System.currentTimeMillis();
        if (!manual) {
            long ultima = prefs.getLong(PREF_ULTIMA_CHECAGEM, 0);
            if (agora - ultima < 24L * 60 * 60 * 1000) return;
            if (agora < prefs.getLong(PREF_ATUALIZACAO_ADIADA, 0)) return;
        }
        prefs.edit().putLong(PREF_ULTIMA_CHECAGEM, agora).apply();
        new Thread(new Runnable() {
            @Override public void run() {
                String tag = null;
                String urlApk = null;
                try {
                    HttpURLConnection conexao = (HttpURLConnection)
                            new URL(Atualizacao.URL_LATEST).openConnection();
                    conexao.setConnectTimeout(8000);
                    conexao.setReadTimeout(8000);
                    conexao.setRequestProperty("User-Agent",
                            "ArquivosDaRaposa/" + Atualizacao.VERSAO_ATUAL);
                    conexao.setRequestProperty("Accept",
                            "application/vnd.github+json");
                    if (conexao.getResponseCode() == 200) {
                        InputStream entrada = conexao.getInputStream();
                        ByteArrayOutputStream buffer =
                                new ByteArrayOutputStream();
                        byte[] pedaco = new byte[8192];
                        int lidos;
                        while ((lidos = entrada.read(pedaco)) > 0) {
                            buffer.write(pedaco, 0, lidos);
                            if (buffer.size() > 512 * 1024) break;
                        }
                        entrada.close();
                        String json = new String(buffer.toByteArray(),
                                "UTF-8");
                        tag = Atualizacao.tagDoJson(json);
                        urlApk = Atualizacao.urlApkDoJson(json);
                    }
                    conexao.disconnect();
                } catch (Exception ignorado) {
                    // Sem rede ou GitHub fora: silêncio, sem incomodar.
                }
                final String tagFinal = tag;
                final String urlFinal = urlApk;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (Atualizacao.temAtualizacao(tagFinal)
                                && urlFinal != null) {
                            atualizacaoTag = tagFinal;
                            atualizacaoUrlApk = urlFinal;
                            mostrarCartaoAtualizacao(tagFinal);
                        } else if (manual) {
                            Toast.makeText(MainActivity.this,
                                    tagFinal == null
                                            ? "Não consegui verificar agora."
                                            : "Já está na versão mais "
                                                    + "recente (v"
                                                    + Atualizacao.VERSAO_ATUAL
                                                    + ").",
                                    Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            }
        }, "checar-atualizacao").start();
    }

    /** Baixa o .apk da release pra Download/APKs e oferece instalar. */
    private void baixarAtualizacao() {
        if (atualizacaoUrlApk == null) return;
        final String url = atualizacaoUrlApk;
        final String nome = "ArquivosDaRaposa-" + atualizacaoTag + ".apk";
        Toast.makeText(this, "Baixando " + atualizacaoTag + "…",
                Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override public void run() {
                File destino = null;
                try {
                    File pasta = new File(
                            Environment.getExternalStorageDirectory(),
                            "Download/APKs");
                    if (!pasta.exists()) pasta.mkdirs();
                    destino = new File(pasta, nome);
                    HttpURLConnection conexao = (HttpURLConnection)
                            new URL(url).openConnection();
                    conexao.setConnectTimeout(15000);
                    conexao.setReadTimeout(30000);
                    conexao.setInstanceFollowRedirects(true);
                    conexao.setRequestProperty("User-Agent",
                            "ArquivosDaRaposa/" + Atualizacao.VERSAO_ATUAL);
                    InputStream entrada = conexao.getInputStream();
                    FileOutputStream saida =
                            new FileOutputStream(destino);
                    byte[] pedaco = new byte[16384];
                    int lidos;
                    while ((lidos = entrada.read(pedaco)) > 0) {
                        saida.write(pedaco, 0, lidos);
                    }
                    saida.close();
                    entrada.close();
                    conexao.disconnect();
                } catch (Exception e) {
                    destino = null;
                }
                final File baixado = destino;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (baixado == null || !baixado.exists()
                                || baixado.length() == 0) {
                            Toast.makeText(MainActivity.this,
                                    "Não consegui baixar a atualização.",
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                        esconderCartaoAtualizacao();
                        Item it = new Item();
                        it.arquivo = baixado;
                        it.nome = baixado.getName();
                        it.tamanho = baixado.length();
                        oferecerInstalar(it);
                    }
                });
            }
        }, "baixar-atualizacao").start();
    }

    private void instalarApk(Item it) {
        try {
            if (Build.VERSION.SDK_INT >= 26
                    && !getPackageManager().canRequestPackageInstalls()) {
                new AlertDialog.Builder(this)
                        .setTitle("Permitir instalar deste app")
                        .setMessage("O Android pede uma permissão "
                                + "antes: na tela que vai abrir, ligue "
                                + "\"Permitir desta fonte\" pro "
                                + "Arquivos da Raposa e toque no .apk "
                                + "de novo.")
                        .setPositiveButton("Abrir configurações",
                                new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(
                                            DialogInterface d, int q) {
                                        try {
                                            startActivity(new Intent(
                                                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                                    Uri.parse("package:"
                                                            + getPackageName())));
                                        } catch (Exception ignorado) { }
                                    }
                                })
                        .setNegativeButton("Agora não", null)
                        .show();
                return;
            }
            Uri uri;
            File raiz = Environment.getExternalStorageDirectory();
            // Canonicalizado dos dois lados (v0.13): /sdcard,
            // /storage/emulated/0 e /storage/self/primary são o
            // mesmo lugar; comparar texto cru recusava APK legítimo.
            if (Instalador.dentroDaRaiz(raiz, it.arquivo)) {
                uri = ApkProvider.uriPara(it.arquivo);
            } else {
                // Cópia no cache (veio de outro app): o provider só
                // serve o armazenamento externo. Orienta salvar na
                // Download e tocar aqui dentro.
                Toast.makeText(this,
                        "Pra instalar, salve o .apk na Download e "
                                + "toque nele aqui dentro.",
                        Toast.LENGTH_LONG).show();
                return;
            }
            Intent instalar = new Intent(Intent.ACTION_VIEW);
            instalar.setDataAndType(uri,
                    "application/vnd.android.package-archive");
            instalar.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_ACTIVITY_NEW_TASK);
            // Nunca nós mesmos (v0.13): como o app virou o padrão
            // pra abrir .apk, o intent sem destino voltava pra cá,
            // copiava pro cache e caía na recusa acima — o bug do
            // vídeo do Lucas. Escolhe o instalador do sistema.
            List<ResolveInfo> achados = getPackageManager()
                    .queryIntentActivities(instalar,
                            PackageManager.MATCH_DEFAULT_ONLY);
            List<String[]> candidatos = new ArrayList<String[]>();
            for (ResolveInfo info : achados) {
                if (info.activityInfo != null) {
                    candidatos.add(new String[]{
                            info.activityInfo.packageName,
                            info.activityInfo.name});
                }
            }
            String[] escolhido = Instalador.escolherInstalador(
                    candidatos, getPackageName());
            if (escolhido == null) {
                Toast.makeText(this,
                        "Não achei o instalador do sistema neste "
                                + "aparelho. O .apk continua guardado "
                                + "onde estava.",
                        Toast.LENGTH_LONG).show();
                return;
            }
            instalar.setComponent(new ComponentName(
                    escolhido[0], escolhido[1]));
            grantUriPermission(escolhido[0], uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(instalar);
        } catch (Exception e) {
            Toast.makeText(this,
                    "Não consegui chamar o instalador do sistema.",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void erroVisualizador(String msg) {
        visConteudo.removeAllViews();
        LinearLayout centro = new LinearLayout(this);
        centro.setOrientation(LinearLayout.VERTICAL);
        centro.setGravity(Gravity.CENTER);
        ImageView mascara = new ImageView(this);
        mascara.setImageResource(R.drawable.mascara);
        mascara.setScaleType(ImageView.ScaleType.FIT_CENTER);
        centro.addView(mascara, lp(dp(64), dp(60)));
        TextView t = texto(msg, 13.5f, MUTED, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(20), dp(12), dp(20), 0);
        centro.addView(t);
        visConteudo.addView(centro, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void mostrarConteudoVis(View conteudo) {
        visConteudo.removeAllViews();
        visConteudo.addView(conteudo, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
    }

    // ---- leitura: texto, Markdown, docx, CSV, zip ----

    private void abrirLeitura(final Item it, final int tipo,
                              final int geracao) {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final View conteudo;
                    if (tipo == Visualizador.TIPO_CSV) {
                        Visualizador.TextoLido lido =
                                Visualizador.lerTexto(it.arquivo);
                        final List<String[]> linhas =
                                Visualizador.csvParaLinhas(lido.texto);
                        final boolean truncado = lido.truncado;
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                if (visVivo(geracao)) {
                                    mostrarConteudoVis(
                                            montarTabelaCsv(linhas, truncado));
                                }
                            }
                        });
                        return;
                    }
                    if (tipo == Visualizador.TIPO_ZIP) {
                        final List<Visualizador.EntradaZip> entradas =
                                Visualizador.listarZip(it.arquivo);
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                if (visVivo(geracao)) {
                                    mostrarConteudoVis(
                                            montarListaZip(entradas));
                                }
                            }
                        });
                        return;
                    }
                    final SpannableStringBuilder textoFinal;
                    if (tipo == Visualizador.TIPO_DOCX) {
                        List<Visualizador.Bloco> blocos =
                                Visualizador.docxParaBlocos(it.arquivo);
                        textoFinal = blocosParaTexto(blocos);
                    } else {
                        Visualizador.TextoLido lido =
                                Visualizador.lerTexto(it.arquivo);
                        if (tipo == Visualizador.TIPO_MARKDOWN) {
                            textoFinal = blocosParaTexto(
                                    Visualizador.markdownParaBlocos(lido.texto));
                        } else {
                            textoFinal = new SpannableStringBuilder(lido.texto);
                        }
                        if (lido.truncado) {
                            textoFinal.append("\n\n— arquivo grande: "
                                    + "mostrei só o começo dele. —");
                        }
                    }
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (visVivo(geracao)) {
                                mostrarConteudoVis(
                                        montarLeitura(textoFinal));
                            }
                        }
                    });
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (visVivo(geracao)) {
                                erroVisualizador("Não consegui ler esse "
                                        + "arquivo. Ele continua "
                                        + "guardadinho onde estava.");
                            }
                        }
                    });
                }
            }
        }, "visualizador-leitura").start();
    }

    private View montarLeitura(CharSequence textoLeitura) {
        ScrollView rolagem = new ScrollView(this);
        TextView t = texto("", 15.5f, BRANCO, false);
        t.setText(textoLeitura);
        t.setLineSpacing(dp(4), 1.15f);
        t.setPadding(dp(6), dp(10), dp(6), dp(28));
        t.setTextIsSelectable(true);
        rolagem.addView(t, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return rolagem;
    }

    /** Blocos (Markdown/docx) viram texto com estilo, calmo de ler. */
    private SpannableStringBuilder blocosParaTexto(
            List<Visualizador.Bloco> blocos) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        for (Visualizador.Bloco b : blocos) {
            int inicio = sb.length();
            String prefixo = "";
            if (b.tipo == Visualizador.Bloco.ITEM_LISTA) prefixo = "•  ";
            if (b.tipo == Visualizador.Bloco.CITACAO) prefixo = "│  ";
            sb.append(prefixo);
            anexarInline(sb, b.texto);
            int fim = sb.length();
            float tamanho = 1f;
            int cor = BRANCO;
            boolean negrito = false;
            if (b.tipo == Visualizador.Bloco.TITULO1) {
                tamanho = 1.55f; negrito = true; cor = AMBAR;
            } else if (b.tipo == Visualizador.Bloco.TITULO2) {
                tamanho = 1.3f; negrito = true; cor = AMBAR;
            } else if (b.tipo == Visualizador.Bloco.TITULO3) {
                tamanho = 1.12f; negrito = true;
            } else if (b.tipo == Visualizador.Bloco.CITACAO) {
                cor = MUTED;
            } else if (b.tipo == Visualizador.Bloco.CODIGO) {
                cor = VERDE;
                sb.setSpan(new TypefaceSpan("monospace"), inicio, fim,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                tamanho = 0.88f;
            }
            if (tamanho != 1f) {
                sb.setSpan(new RelativeSizeSpan(tamanho), inicio, fim,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            sb.setSpan(new ForegroundColorSpan(cor), inicio, fim,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (negrito) {
                sb.setSpan(new StyleSpan(Typeface.BOLD), inicio, fim,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            sb.append("\n\n");
        }
        if (blocos.isEmpty()) {
            sb.append("Esse arquivo não tem texto pra mostrar.");
        }
        return sb;
    }

    /** **negrito**, *itálico* e `código` dentro da linha. */
    private void anexarInline(SpannableStringBuilder sb, String linha) {
        int i = 0;
        while (i < linha.length()) {
            if (linha.startsWith("**", i)) {
                int fim = linha.indexOf("**", i + 2);
                if (fim > i + 2) {
                    int inicio = sb.length();
                    sb.append(linha.substring(i + 2, fim));
                    sb.setSpan(new StyleSpan(Typeface.BOLD), inicio,
                            sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = fim + 2;
                    continue;
                }
            }
            if (linha.charAt(i) == '`') {
                int fim = linha.indexOf('`', i + 1);
                if (fim > i + 1) {
                    int inicio = sb.length();
                    sb.append(linha.substring(i + 1, fim));
                    sb.setSpan(new TypefaceSpan("monospace"), inicio,
                            sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new ForegroundColorSpan(VERDE), inicio,
                            sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = fim + 1;
                    continue;
                }
            }
            if (linha.charAt(i) == '*' && i + 1 < linha.length()
                    && linha.charAt(i + 1) != '*') {
                int fim = linha.indexOf('*', i + 1);
                if (fim > i + 1) {
                    int inicio = sb.length();
                    sb.append(linha.substring(i + 1, fim));
                    sb.setSpan(new StyleSpan(Typeface.ITALIC), inicio,
                            sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    i = fim + 1;
                    continue;
                }
            }
            sb.append(linha.charAt(i));
            i++;
        }
    }

    private View montarTabelaCsv(List<String[]> linhas, boolean truncado) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int mostrar = Math.min(linhas.size(), 200);
        String aviso = linhas.size() + (linhas.size() == 1
                ? " linha" : " linhas");
        if (linhas.size() > mostrar) {
            aviso += " · mostrando as primeiras " + mostrar;
        }
        if (truncado) aviso += " · arquivo grande, li só o começo";
        TextView topo = texto(aviso, 12, MUTED, false);
        topo.setPadding(dp(4), dp(8), dp(4), dp(8));
        col.addView(topo);

        TableLayout tabela = new TableLayout(this);
        for (int r = 0; r < mostrar; r++) {
            TableRow linha = new TableRow(this);
            String[] celulas = linhas.get(r);
            for (String celula : celulas) {
                TextView c = texto(celula, 13, r == 0 ? AMBAR : BRANCO,
                        r == 0);
                c.setPadding(dp(8), dp(6), dp(8), dp(6));
                c.setSingleLine(true);
                linha.addView(c);
            }
            tabela.addView(linha);
        }
        HorizontalScrollView horiz = new HorizontalScrollView(this);
        horiz.addView(tabela, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        ScrollView vert = new ScrollView(this);
        vert.addView(horiz, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(vert, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return col;
    }

    private View montarListaZip(List<Visualizador.EntradaZip> entradas) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        long total = 0;
        for (Visualizador.EntradaZip e : entradas) {
            if (e.tamanho > 0) total += e.tamanho;
        }
        TextView topo = texto(entradas.size() + " itens dentro · "
                + formatarTamanho(total) + " no total (sem extrair nada)",
                12, MUTED, false);
        topo.setPadding(dp(4), dp(8), dp(4), dp(8));
        col.addView(topo);

        LinearLayout lista = new LinearLayout(this);
        lista.setOrientation(LinearLayout.VERTICAL);
        int mostrar = Math.min(entradas.size(), 500);
        for (int i = 0; i < mostrar; i++) {
            Visualizador.EntradaZip e = entradas.get(i);
            LinearLayout linha = new LinearLayout(this);
            linha.setOrientation(LinearLayout.HORIZONTAL);
            linha.setBackground(vidro());
            linha.setPadding(dp(12), dp(9), dp(12), dp(9));
            TextView nome = texto((e.pasta ? "▸ " : "") + e.nome,
                    13, BRANCO, false);
            nome.setSingleLine(true);
            nome.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            linha.addView(nome, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (!e.pasta && e.tamanho >= 0) {
                linha.addView(texto(formatarTamanho(e.tamanho),
                        11.5f, MUTED, false));
            }
            LinearLayout.LayoutParams lpLinha = margemTopo(6);
            lista.addView(linha, lpLinha);
        }
        if (entradas.size() > mostrar) {
            TextView mais = texto("… e mais "
                    + (entradas.size() - mostrar) + " itens.",
                    12, MUTED, false);
            mais.setPadding(dp(4), dp(10), dp(4), dp(10));
            lista.addView(mais);
        }
        ScrollView rolagem = new ScrollView(this);
        rolagem.addView(lista, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(rolagem, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return col;
    }

    // ---- imagem com zoom ----

    private void abrirImagem(final File arquivo, final int geracao) {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    BitmapFactory.Options limites =
                            new BitmapFactory.Options();
                    limites.inJustDecodeBounds = true;
                    BitmapFactory.decodeFile(arquivo.getAbsolutePath(),
                            limites);
                    int amostra = 1;
                    while (limites.outWidth / (amostra * 2) >= 2048
                            || limites.outHeight / (amostra * 2) >= 2048) {
                        amostra *= 2;
                    }
                    BitmapFactory.Options opcoes = new BitmapFactory.Options();
                    opcoes.inSampleSize = amostra;
                    final Bitmap bitmap = BitmapFactory.decodeFile(
                            arquivo.getAbsolutePath(), opcoes);
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (!visVivo(geracao)) return;
                            if (bitmap == null) {
                                erroVisualizador("Não consegui mostrar "
                                        + "essa imagem.");
                                return;
                            }
                            ZoomImageView zoom = new ZoomImageView(
                                    MainActivity.this);
                            zoom.setImageBitmap(bitmap);
                            mostrarConteudoVis(zoom);
                        }
                    });
                } catch (Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (visVivo(geracao)) {
                                erroVisualizador("Não consegui mostrar "
                                        + "essa imagem.");
                            }
                        }
                    });
                }
            }
        }, "visualizador-imagem").start();
    }

    // ---- PDF página a página ----

    private void abrirPdf(final File arquivo, final int geracao) {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    ParcelFileDescriptor fd = ParcelFileDescriptor.open(
                            arquivo, ParcelFileDescriptor.MODE_READ_ONLY);
                    PdfRenderer renderer = new PdfRenderer(fd);
                    synchronized (pdfTrava) {
                        if (!visVivo(geracao)) {
                            renderer.close();
                            fd.close();
                            return;
                        }
                        pdfFd = fd;
                        pdfAtual = renderer;
                    }
                    final int paginas = renderer.getPageCount();
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (!visVivo(geracao)) return;
                            if (paginas == 0) {
                                erroVisualizador("Esse PDF não tem "
                                        + "páginas pra mostrar.");
                                return;
                            }
                            visPagina.setText("1/" + paginas);
                            final ListView lista = new ListView(
                                    MainActivity.this);
                            lista.setDivider(null);
                            lista.setDividerHeight(dp(10));
                            lista.setAdapter(new PdfAdapter(paginas, geracao));
                            lista.setOnScrollListener(
                                    new android.widget.AbsListView
                                            .OnScrollListener() {
                                @Override public void onScrollStateChanged(
                                        android.widget.AbsListView v,
                                        int estado) { }
                                @Override public void onScroll(
                                        android.widget.AbsListView v,
                                        int primeiro, int visiveis,
                                        int total) {
                                    visPagina.setText((primeiro + 1)
                                            + "/" + total);
                                }
                            });
                            mostrarConteudoVis(lista);
                        }
                    });
                } catch (Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (visVivo(geracao)) {
                                erroVisualizador("Não consegui abrir "
                                        + "esse PDF. Ele continua "
                                        + "guardadinho onde estava.");
                            }
                        }
                    });
                }
            }
        }, "visualizador-pdf").start();
    }

    private class PdfAdapter extends BaseAdapter {
        private final int paginas;
        private final int geracao;
        private final LruCache<Integer, Bitmap> cache =
                new LruCache<Integer, Bitmap>(10);

        PdfAdapter(int paginas, int geracao) {
            this.paginas = paginas;
            this.geracao = geracao;
        }

        @Override public int getCount() { return paginas; }
        @Override public Object getItem(int pos) { return pos; }
        @Override public long getItemId(int pos) { return pos; }

        @Override
        public View getView(final int pos, View convertView,
                            ViewGroup parent) {
            final ZoomImageView pagina = new ZoomImageView(
                    MainActivity.this);
            pagina.setBackgroundColor(Color.parseColor("#10263F"));
            int larguraTela = getResources().getDisplayMetrics().widthPixels
                    - dp(28);
            // Altura provisória (A4); ajusta quando a página renderiza.
            pagina.setLayoutParams(new android.widget.AbsListView
                    .LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                            (int) (larguraTela * 1.414f)));
            Bitmap pronta = cache.get(pos);
            if (pronta != null) {
                pagina.setImageBitmap(pronta);
                ajustarAltura(pagina, pronta);
                return pagina;
            }
            pagina.setTag(pos);
            final int larguraRender = Math.min(larguraTela * 2, 1800);
            new Thread(new Runnable() {
                @Override public void run() {
                    Bitmap bitmap = renderizarPagina(pos, larguraRender);
                    if (bitmap == null) return;
                    cache.put(pos, bitmap);
                    final Bitmap finalBitmap = bitmap;
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (!visVivo(geracao)) return;
                            Object tag = pagina.getTag();
                            if (tag instanceof Integer
                                    && ((Integer) tag) == pos) {
                                pagina.setImageBitmap(finalBitmap);
                                ajustarAltura(pagina, finalBitmap);
                            }
                        }
                    });
                }
            }, "visualizador-pagina").start();
            return pagina;
        }

        private void ajustarAltura(ZoomImageView pagina, Bitmap bitmap) {
            int larguraTela = getResources().getDisplayMetrics().widthPixels
                    - dp(28);
            int altura = (int) ((float) larguraTela * bitmap.getHeight()
                    / bitmap.getWidth());
            pagina.setLayoutParams(new android.widget.AbsListView
                    .LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                            altura));
        }

        private Bitmap renderizarPagina(int pos, int larguraRender) {
            synchronized (pdfTrava) {
                if (pdfAtual == null || !visVivo(geracao)) return null;
                PdfRenderer.Page pagina = null;
                try {
                    pagina = pdfAtual.openPage(pos);
                    int alturaRender = (int) ((float) larguraRender
                            * pagina.getHeight() / pagina.getWidth());
                    Bitmap bitmap = Bitmap.createBitmap(larguraRender,
                            alturaRender, Bitmap.Config.ARGB_8888);
                    bitmap.eraseColor(Color.WHITE);
                    pagina.render(bitmap, null, null,
                            PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    return bitmap;
                } catch (Exception e) {
                    return null;
                } finally {
                    if (pagina != null) {
                        try { pagina.close(); } catch (Exception ig) { }
                    }
                }
            }
        }
    }

    // ---- áudio e vídeo simples ----

    private void abrirAudio(final Item it, final int geracao) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(dp(16), dp(40), dp(16), dp(16));
        ImageView mascara = new ImageView(this);
        mascara.setImageResource(R.drawable.mascara);
        mascara.setScaleType(ImageView.ScaleType.FIT_CENTER);
        col.addView(mascara, lp(dp(110), dp(102)));
        TextView nome = texto(it.nome, 15, BRANCO, true);
        nome.setGravity(Gravity.CENTER);
        nome.setPadding(0, dp(16), 0, dp(4));
        col.addView(nome);
        final TextView tempos = texto("0:00 / 0:00", 12, MUTED, false);
        col.addView(tempos);
        final SeekBar barra = new SeekBar(this);
        col.addView(barra, margemTopo(10));
        final TextView botao = botaoPrincipal("▶  Tocar");
        col.addView(botao, margemTopo(14));
        mostrarConteudoVis(col);

        try {
            audioAtual = new MediaPlayer();
            audioAtual.setDataSource(it.arquivo.getAbsolutePath());
            audioAtual.setOnPreparedListener(
                    new MediaPlayer.OnPreparedListener() {
                @Override public void onPrepared(MediaPlayer mp) {
                    if (!visVivo(geracao)) return;
                    barra.setMax(Math.max(1, mp.getDuration()));
                    tempos.setText("0:00 / " + tempoCurto(mp.getDuration()));
                }
            });
            audioAtual.setOnCompletionListener(
                    new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer mp) {
                    botao.setText("▶  Tocar");
                }
            });
            audioAtual.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override public boolean onError(MediaPlayer mp,
                                                 int qual, int extra) {
                    if (visVivo(geracao)) {
                        erroVisualizador("Não consegui tocar esse áudio.");
                    }
                    return true;
                }
            });
            audioAtual.prepareAsync();
        } catch (Exception e) {
            erroVisualizador("Não consegui tocar esse áudio.");
            return;
        }

        botao.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (audioAtual == null) return;
                try {
                    if (audioAtual.isPlaying()) {
                        audioAtual.pause();
                        botao.setText("▶  Tocar");
                    } else {
                        audioAtual.start();
                        botao.setText("❚❚  Pausar");
                    }
                } catch (Exception ignorado) { }
            }
        });
        barra.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int valor,
                                                    boolean doUsuario) {
                if (doUsuario && audioAtual != null) {
                    try { audioAtual.seekTo(valor); }
                    catch (Exception ignorado) { }
                }
            }
            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) { }
        });
        visRelogio = new Runnable() {
            @Override public void run() {
                if (!visVivo(geracao) || audioAtual == null) return;
                try {
                    int atual = audioAtual.getCurrentPosition();
                    int total = audioAtual.getDuration();
                    if (total > 0) {
                        barra.setMax(total);
                        barra.setProgress(atual);
                        tempos.setText(tempoCurto(atual) + " / "
                                + tempoCurto(total));
                    }
                } catch (Exception ignorado) { }
                visHandler.postDelayed(this, 500);
            }
        };
        visHandler.postDelayed(visRelogio, 500);
    }

    private String tempoCurto(int ms) {
        int seg = Math.max(0, ms / 1000);
        return (seg / 60) + ":" + String.format(Locale.ROOT, "%02d", seg % 60);
    }

    private void abrirVideo(Item it, final int geracao) {
        FrameLayout area = new FrameLayout(this);
        area.setBackgroundColor(Color.BLACK);
        final VideoView video = new VideoView(this);
        MediaController controles = new MediaController(this);
        controles.setAnchorView(video);
        video.setMediaController(controles);
        video.setVideoPath(it.arquivo.getAbsolutePath());
        video.setOnErrorListener(new MediaPlayer.OnErrorListener() {
            @Override public boolean onError(MediaPlayer mp,
                                             int qual, int extra) {
                if (visVivo(geracao)) {
                    erroVisualizador("Não consegui tocar esse vídeo "
                            + "aqui dentro.");
                }
                return true;
            }
        });
        area.addView(video, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        mostrarConteudoVis(area);
        video.start();
    }

    /**
     * Imagem/página com zoom de pinça, arrastar e toque duplo —
     * matriz própria, sem biblioteca.
     */
    private class ZoomImageView extends ImageView {
        private final Matrix matriz = new Matrix();
        private final ScaleGestureDetector pinca;
        private float escalaBase = 1f;
        private float escala = 1f;
        private float ultimoX;
        private float ultimoY;
        private long ultimoToque = 0;
        private boolean ajustado = false;

        ZoomImageView(Context contexto) {
            super(contexto);
            setScaleType(ScaleType.MATRIX);
            pinca = new ScaleGestureDetector(contexto,
                    new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override
                public boolean onScale(ScaleGestureDetector detector) {
                    float nova = escala * detector.getScaleFactor();
                    nova = Math.max(escalaBase,
                            Math.min(escalaBase * 6f, nova));
                    float fator = nova / escala;
                    escala = nova;
                    matriz.postScale(fator, fator,
                            detector.getFocusX(), detector.getFocusY());
                    limitar();
                    setImageMatrix(matriz);
                    return true;
                }
            });
        }

        @Override
        public void setImageBitmap(Bitmap bitmap) {
            super.setImageBitmap(bitmap);
            ajustado = false;
            requestLayout();
        }

        @Override
        protected void onLayout(boolean mudou, int e, int t, int d, int b) {
            super.onLayout(mudou, e, t, d, b);
            if (!ajustado && getDrawable() != null && getWidth() > 0) {
                ajustar();
            }
        }

        private void ajustar() {
            int iw = getDrawable().getIntrinsicWidth();
            int ih = getDrawable().getIntrinsicHeight();
            if (iw <= 0 || ih <= 0) return;
            escalaBase = Math.min((float) getWidth() / iw,
                    (float) getHeight() / ih);
            escala = escalaBase;
            matriz.reset();
            matriz.postScale(escala, escala);
            matriz.postTranslate((getWidth() - iw * escala) / 2f,
                    (getHeight() - ih * escala) / 2f);
            setImageMatrix(matriz);
            ajustado = true;
        }

        private void limitar() {
            if (getDrawable() == null) return;
            float[] v = new float[9];
            matriz.getValues(v);
            float iw = getDrawable().getIntrinsicWidth() * escala;
            float ih = getDrawable().getIntrinsicHeight() * escala;
            float dx = 0;
            float dy = 0;
            if (iw <= getWidth()) {
                dx = (getWidth() - iw) / 2f - v[Matrix.MTRANS_X];
            } else if (v[Matrix.MTRANS_X] > 0) {
                dx = -v[Matrix.MTRANS_X];
            } else if (v[Matrix.MTRANS_X] < getWidth() - iw) {
                dx = getWidth() - iw - v[Matrix.MTRANS_X];
            }
            if (ih <= getHeight()) {
                dy = (getHeight() - ih) / 2f - v[Matrix.MTRANS_Y];
            } else if (v[Matrix.MTRANS_Y] > 0) {
                dy = -v[Matrix.MTRANS_Y];
            } else if (v[Matrix.MTRANS_Y] < getHeight() - ih) {
                dy = getHeight() - ih - v[Matrix.MTRANS_Y];
            }
            matriz.postTranslate(dx, dy);
        }

        @Override
        public boolean onTouchEvent(MotionEvent evento) {
            pinca.onTouchEvent(evento);
            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(
                        escala > escalaBase * 1.05f
                                || evento.getPointerCount() > 1);
            }
            switch (evento.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    long agora = System.currentTimeMillis();
                    if (agora - ultimoToque < 300) {
                        // Toque duplo: alterna entre caber e ampliar.
                        if (escala > escalaBase * 1.05f) {
                            ajustar();
                        } else {
                            float alvo = escalaBase * 2.5f;
                            float fator = alvo / escala;
                            escala = alvo;
                            matriz.postScale(fator, fator,
                                    evento.getX(), evento.getY());
                            limitar();
                            setImageMatrix(matriz);
                        }
                        ultimoToque = 0;
                    } else {
                        ultimoToque = agora;
                    }
                    ultimoX = evento.getX();
                    ultimoY = evento.getY();
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (evento.getPointerCount() == 1
                            && escala > escalaBase * 1.05f) {
                        matriz.postTranslate(evento.getX() - ultimoX,
                                evento.getY() - ultimoY);
                        limitar();
                        setImageMatrix(matriz);
                    }
                    ultimoX = evento.getX();
                    ultimoY = evento.getY();
                    break;
                default:
                    break;
            }
            return true;
        }
    }

    // ------------------------------------------------------- organizador

    private void abrirRevisar() {
        mostrarTela(1);
        resultadoTitulo = null;
        resultadoTexto = null;
        gerarProposta();
    }

    /** Escaneia SÓ as pastas autorizadas e monta a proposta. Não move nada. */
    private void gerarProposta() {
        propostas.clear();
        propostaAdapter.notifyDataSetChanged();
        if (!temAcessoTotal()) {
            atualizarRevisar("Falta liberar o acesso",
                    "Libere no Início e volte aqui.");
            return;
        }
        if (escopo.isEmpty()) {
            atualizarRevisar("Nenhuma pasta autorizada",
                    "Autorize uma pasta em Ajustes.");
            return;
        }
        revisarStatus.setText("Farejando…");
        final Set<String> escopoSnapshot = new HashSet<String>(escopo);
        new Thread(new Runnable() {
            @Override public void run() {
                final List<Proposta> resultado = new ArrayList<Proposta>();
                List<String> nomes = new ArrayList<String>(escopoSnapshot);
                Collections.sort(nomes, String.CASE_INSENSITIVE_ORDER);
                for (String nomePasta : nomes) {
                    File dir = new File(raizArmazenamento(), nomePasta);
                    if (!dir.isDirectory()) continue;
                    File[] filhos = dir.listFiles();
                    if (filhos == null) continue;
                    for (File f : filhos) {
                        // Só arquivos soltos no topo: sem recursão, sem
                        // pastas, sem ocultos.
                        if (!f.isFile() || f.getName().startsWith(".")) continue;
                        Proposta pr = new Proposta();
                        pr.origem = f;
                        pr.pastaAutorizada = nomePasta;
                        pr.categoria = Organizador.categoriaPara(f.getName());
                        pr.tamanho = f.length();
                        pr.marcado = true;
                        resultado.add(pr);
                    }
                }
                final Collator colator = Collator.getInstance(new Locale("pt", "BR"));
                Collections.sort(resultado, new Comparator<Proposta>() {
                    @Override public int compare(Proposta a, Proposta b) {
                        int c = colator.compare(a.pastaAutorizada, b.pastaAutorizada);
                        if (c != 0) return c;
                        c = colator.compare(a.categoria, b.categoria);
                        if (c != 0) return c;
                        return colator.compare(a.origem.getName(), b.origem.getName());
                    }
                });
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        propostas.clear();
                        propostas.addAll(resultado);
                        propostaAdapter.notifyDataSetChanged();
                        atualizarRevisar(null, null);
                    }
                });
            }
        }).start();
    }

    /**
     * Fareja pastas vazias nas subpastas do escopo e monta a lista de
     * revisão (caixinhas, como tudo que remove). Não remove nada:
     * quem remove é o executarProposta, só os marcados, revalidando
     * o vazio na hora. Pasta de topo não-sistema vazia inteira entra
     * como um item só (v0.14); pasta do sistema nunca.
     */
    private void gerarPropostaPastasVazias() {
        propostas.clear();
        propostaAdapter.notifyDataSetChanged();
        if (!temAcessoTotal()) {
            atualizarRevisar("Falta liberar o acesso",
                    "Libere no Início e volte aqui.");
            return;
        }
        if (escopo.isEmpty()) {
            atualizarRevisar("Nenhuma pasta autorizada",
                    "Autorize uma pasta em Ajustes.");
            return;
        }
        revisarStatus.setText("Farejando pastas vazias…");
        final Set<String> escopoSnapshot = new HashSet<String>(escopo);
        new Thread(new Runnable() {
            @Override public void run() {
                final List<Proposta> resultado = new ArrayList<Proposta>();
                for (String relativo : PonteProposta.encontrarPastasVazias(
                        raizArmazenamento(), escopoSnapshot)) {
                    Proposta pr = new Proposta();
                    pr.origem = new File(raizArmazenamento(), relativo);
                    pr.pastaAutorizada = relativo.split("/")[0];
                    pr.pastaVazia = true;
                    pr.relativo = relativo;
                    pr.marcado = true;
                    resultado.add(pr);
                }
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        propostas.clear();
                        propostas.addAll(resultado);
                        propostaAdapter.notifyDataSetChanged();
                        if (resultado.isEmpty()) {
                            atualizarRevisar("Nenhuma pasta vazia",
                                    "As pastas de " + textoEscopo()
                                            + " têm arquivo dentro "
                                            + "ou nem existem.");
                        } else {
                            atualizarRevisar(null, null);
                        }
                    }
                });
            }
        }).start();
    }

    private int contarMarcados() {
        int n = 0;
        for (Proposta pr : propostas) if (pr.marcado) n++;
        return n;
    }

    private void marcarTodos(boolean marcar) {
        for (Proposta pr : propostas) pr.marcado = marcar;
        propostaAdapter.notifyDataSetChanged();
        atualizarRevisar(null, null);
    }

    /** Pinta a tela Revisar conforme o estado (proposta, vazio, resultado). */
    private void atualizarRevisar(String vazioTitulo, String vazioTexto) {
        atualizarCartaoAhri();
        boolean temProposta = !propostas.isEmpty();
        boolean ahriAguardando = propostaAhri != null
                && propostaAhri.aguardando();
        revisarAcoes.setVisibility(temProposta ? View.VISIBLE : View.GONE);
        botaoExecutar.setVisibility(temProposta ? View.VISIBLE : View.GONE);
        // Com proposta da Ahri no topo, o cartão vazio do organizador
        // só aparece pra mostrar resultado — sem roubar a cena dela.
        boolean mostrarVazio = !temProposta
                && (!ahriAguardando || resultadoTitulo != null);
        revisarVazio.setVisibility(mostrarVazio ? View.VISIBLE : View.GONE);
        botaoDesfazerRevisar.setVisibility(
                !temProposta && temUltimaLeva() ? View.VISIBLE : View.GONE);

        if (temProposta) {
            int marcados = contarMarcados();
            boolean soPastasVazias = propostas.get(0).pastaVazia;
            revisarStatus.setText(soPastasVazias
                    ? "Pastas vazias encontradas" : "Proposta pronta");
            revisarContador.setText(marcados + " de " + propostas.size() + " marcados");
            botaoExecutar.setText(organizando
                    ? (soPastasVazias ? "Removendo…" : "Organizando…")
                    : (soPastasVazias
                            ? "Remover as " + marcados + " marcadas"
                            : "Organizar os " + marcados + " marcados"));
            botaoExecutar.setEnabled(!organizando && marcados > 0);
            botaoExecutar.setAlpha(!organizando && marcados > 0 ? 1f : 0.55f);
        } else if (resultadoTitulo != null) {
            revisarStatus.setText("Organização concluída");
            revisarVazioTitulo.setText(resultadoTitulo);
            revisarVazioTexto.setText(resultadoTexto);
        } else if (vazioTitulo != null) {
            revisarStatus.setText("Revisar proposta");
            revisarVazioTitulo.setText(vazioTitulo);
            revisarVazioTexto.setText(vazioTexto);
        } else {
            revisarStatus.setText("Revisar proposta");
            revisarVazioTitulo.setText("Tudo organizado por aqui");
            revisarVazioTexto.setText("Nenhum arquivo solto em "
                    + textoEscopo() + ".");
        }
    }

    /** Executa SÓ os marcados. Nunca sobrescreve, nunca apaga além da origem do mover. */
    private void executarProposta() {
        if (organizando) return;
        final List<Proposta> escolhidas = new ArrayList<Proposta>();
        for (Proposta pr : propostas) if (pr.marcado) escolhidas.add(pr);
        if (escolhidas.isEmpty()) return;
        organizando = true;
        atualizarRevisar(null, null);

        new Thread(new Runnable() {
            @Override public void run() {
                String leva = String.valueOf(System.currentTimeMillis());
                List<Movimento> feitos = new ArrayList<Movimento>();
                List<String> falhas = new ArrayList<String>();
                int itensFeitos = 0;
                for (Proposta pr : escolhidas) {
                    if (pr.pastaVazia) {
                        // Remover pasta vazia: revalida o vazio na hora;
                        // cada pasta removida vira um registro no
                        // histórico, pro desfazer recriar a estrutura.
                        PonteProposta.Item item = new PonteProposta.Item();
                        item.acao = "pasta-vazia";
                        item.de = pr.relativo;
                        List<File> removidas = new ArrayList<File>();
                        String erro = PonteProposta.removerPastaVazia(
                                item, raizArmazenamento(), escopo, removidas);
                        for (File removida : removidas) {
                            Movimento m = new Movimento();
                            m.leva = leva;
                            m.quando = System.currentTimeMillis();
                            m.origem = removida;
                            m.pastaVazia = true;
                            feitos.add(m);
                        }
                        if (erro == null) {
                            itensFeitos++;
                            registrarRemocaoPastaTopo(pr.relativo);
                        } else {
                            falhas.add(pr.relativo + " — " + erro);
                        }
                        continue;
                    }
                    // Trava de escopo de novo, na hora de mexer: a origem
                    // tem que estar direto dentro de uma pasta autorizada.
                    File pai = pr.origem.getParentFile();
                    if (pai == null || !escopo.contains(pai.getName())
                            || !pai.getParentFile().equals(raizArmazenamento())) {
                        falhas.add(pr.origem.getName() + " — fora do escopo, não mexi");
                        continue;
                    }
                    File destinoDir = new File(pai, pr.categoria);
                    if (!destinoDir.isDirectory() && !destinoDir.mkdirs()) {
                        falhas.add(pr.origem.getName() + " — não criei " + pr.categoria);
                        continue;
                    }
                    File destino = Organizador.nomeLivre(destinoDir, pr.origem.getName());
                    String erro = moverArquivo(pr.origem, destino);
                    if (erro == null) {
                        Movimento m = new Movimento();
                        m.leva = leva;
                        m.quando = System.currentTimeMillis();
                        m.origem = pr.origem;
                        m.destino = destino;
                        feitos.add(m);
                        itensFeitos++;
                    } else {
                        falhas.add(pr.origem.getName() + " — " + erro);
                    }
                }
                if (!feitos.isEmpty()) registrarMovimentos(feitos);
                final int totalFeitos = itensFeitos;
                final boolean soPastas = !escolhidas.isEmpty()
                        && escolhidas.get(0).pastaVazia;
                final List<String> falhasFinal = falhas;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        organizando = false;
                        propostas.clear();
                        propostaAdapter.notifyDataSetChanged();
                        resultadoTitulo = soPastas
                                ? (totalFeitos == 1
                                        ? "1 pasta vazia removida"
                                        : totalFeitos
                                                + " pastas vazias removidas")
                                : (totalFeitos == 1
                                        ? "1 arquivo organizado"
                                        : totalFeitos
                                                + " arquivos organizados");
                        StringBuilder txt = new StringBuilder(soPastas
                                ? "Só saiu pasta vazia de verdade. "
                                        + "Dá pra desfazer e recriar."
                                : "Cada um foi pra sua categoria. "
                                        + "Dá pra desfazer.");
                        if (!falhasFinal.isEmpty()) {
                            txt.append("\n\nNão consegui:");
                            for (String f : falhasFinal) txt.append("\n• ").append(f);
                        }
                        resultadoTexto = txt.toString();
                        atualizarRevisar(null, null);
                    }
                });
            }
        }).start();
    }

    /** Move sem sobrescrever: a mecânica única mora no Organizador. */
    private String moverArquivo(File origem, File destino) {
        return Organizador.moverArquivo(origem, destino);
    }

    // ------------------------------------------------ histórico e desfazer

    private File arquivoHistorico() {
        return new File(getFilesDir(), HISTORICO);
    }

    private String codificar(String caminho) {
        return Base64.getEncoder().encodeToString(
                caminho.getBytes(StandardCharsets.UTF_8));
    }

    private String decodificar(String texto) {
        return new String(Base64.getDecoder().decode(texto),
                StandardCharsets.UTF_8);
    }

    /** Uma linha do histórico: mover tem 4 campos; pasta-vazia, 5. */
    private String linhaHistorico(Movimento m) {
        if (m.pastaVazia) {
            return m.leva + "\t" + m.quando + "\t"
                    + codificar(m.origem.getAbsolutePath()) + "\t\t"
                    + "pasta-vazia\n";
        }
        return m.leva + "\t" + m.quando + "\t"
                + codificar(m.origem.getAbsolutePath()) + "\t"
                + codificar(m.destino.getAbsolutePath()) + "\n";
    }

    private synchronized void registrarMovimentos(List<Movimento> movimentos) {
        try {
            Writer w = new OutputStreamWriter(
                    new FileOutputStream(arquivoHistorico(), true),
                    StandardCharsets.UTF_8);
            for (Movimento m : movimentos) {
                w.write(linhaHistorico(m));
            }
            w.close();
        } catch (Exception ignorado) {
            // Sem histórico não há desfazer; o mover em si já aconteceu.
        }
    }

    private synchronized List<Movimento> lerHistorico() {
        List<Movimento> lista = new ArrayList<Movimento>();
        File f = arquivoHistorico();
        if (!f.isFile()) return lista;
        try {
            BufferedReader r = new BufferedReader(new InputStreamReader(
                    new FileInputStream(f), StandardCharsets.UTF_8));
            String linha;
            while ((linha = r.readLine()) != null) {
                String[] partes = linha.split("\t");
                if (partes.length < 4) continue;
                Movimento m = new Movimento();
                m.leva = partes[0];
                m.quando = Long.parseLong(partes[1]);
                m.origem = new File(decodificar(partes[2]));
                m.pastaVazia = partes.length >= 5
                        && partes[4].equals("pasta-vazia");
                m.destino = m.pastaVazia ? null
                        : new File(decodificar(partes[3]));
                lista.add(m);
            }
            r.close();
        } catch (Exception ignorado) {
            // histórico ilegível = sem desfazer, sem drama
        }
        return lista;
    }

    private synchronized void reescreverHistorico(List<Movimento> movimentos) {
        try {
            Writer w = new OutputStreamWriter(
                    new FileOutputStream(arquivoHistorico(), false),
                    StandardCharsets.UTF_8);
            for (Movimento m : movimentos) {
                w.write(linhaHistorico(m));
            }
            w.close();
        } catch (Exception ignorado) { }
    }

    private boolean temUltimaLeva() {
        return !lerHistorico().isEmpty();
    }

    /** Reverte os movimentos da última leva registrada. */
    private void desfazerUltima() {
        if (organizando) return;
        final List<Movimento> historico = lerHistorico();
        if (historico.isEmpty()) {
            Toast.makeText(this, "Nada pra desfazer.", Toast.LENGTH_SHORT).show();
            return;
        }
        final String ultimaLeva = historico.get(historico.size() - 1).leva;
        organizando = true;
        new Thread(new Runnable() {
            @Override public void run() {
                int revertidos = 0;
                int pastasRecriadas = 0;
                List<Movimento> restantes = new ArrayList<Movimento>();
                List<File> categoriasParaLimpar = new ArrayList<File>();
                // De trás pra frente, como desfazer de verdade.
                for (int i = historico.size() - 1; i >= 0; i--) {
                    Movimento m = historico.get(i);
                    if (!m.leva.equals(ultimaLeva)) {
                        restantes.add(0, m);
                        continue;
                    }
                    if (m.pastaVazia) {
                        // Desfazer remoção de pasta vazia = recriar a
                        // estrutura do jeitinho que ela era.
                        List<File> uma = new ArrayList<File>();
                        uma.add(m.origem);
                        if (PonteProposta.recriarPastas(uma) == 1) {
                            pastasRecriadas++;
                            registrarVoltaPastaTopo(m.origem);
                        } else {
                            restantes.add(0, m);
                        }
                        continue;
                    }
                    if (!m.destino.exists()) {
                        continue; // já não está lá; nada a reverter
                    }
                    File paiOrigem = m.origem.getParentFile();
                    if (paiOrigem != null && !paiOrigem.isDirectory()) {
                        paiOrigem.mkdirs();
                    }
                    File alvo = Organizador.nomeLivre(paiOrigem, m.origem.getName());
                    // Pasta inteira da quarentena volta como pasta
                    // (v0.15); arquivo volta como arquivo.
                    String erro = m.destino.isDirectory()
                            ? Organizador.moverPasta(m.destino, alvo)
                            : moverArquivo(m.destino, alvo);
                    if (erro == null) {
                        revertidos++;
                        registrarVoltaPastaTopo(alvo);
                        // Desfazer um "mandar pra quarentena" tira o
                        // registro dos metadados junto.
                        File paiDestino = m.destino.getParentFile();
                        if (paiDestino != null
                                && paiDestino.getName().equals(Quarentena.PASTA)) {
                            removerRegistroQuarentena(m.destino.getName());
                        }
                        File categoria = m.destino.getParentFile();
                        if (categoria != null
                                && !categoriasParaLimpar.contains(categoria)) {
                            categoriasParaLimpar.add(categoria);
                        }
                    } else {
                        restantes.add(0, m); // fica pra tentar de novo depois
                    }
                }
                // Subpasta de categoria que ficou vazia some junto.
                for (File categoria : categoriasParaLimpar) {
                    if (categoria.getName().equals(Quarentena.PASTA)) continue;
                    String[] dentro = categoria.list();
                    if (dentro != null && dentro.length == 0) categoria.delete();
                }
                reescreverHistorico(restantes);
                final int total = revertidos;
                final int totalPastas = pastasRecriadas;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        organizando = false;
                        String msg;
                        if (totalPastas > 0 && total == 0) {
                            msg = totalPastas == 1
                                    ? "1 pasta vazia recriada."
                                    : totalPastas
                                            + " pastas vazias recriadas.";
                        } else if (totalPastas > 0) {
                            msg = total + " arquivo(s) voltaram e "
                                    + totalPastas
                                    + " pasta(s) vazia(s) recriada(s).";
                        } else {
                            msg = total == 1
                                    ? "1 arquivo voltou pro lugar."
                                    : total + " arquivos voltaram pro lugar.";
                        }
                        Toast.makeText(MainActivity.this, msg,
                                Toast.LENGTH_LONG).show();
                        if (telaAtual == 1) {
                            resultadoTitulo = "Organização desfeita";
                            resultadoTexto = msg;
                            atualizarRevisar(null, null);
                        } else {
                            atualizarInicio();
                        }
                    }
                });
            }
        }).start();
    }

    // ------------------------------------------- proposta da Ahri (ponte)

    /** A proposta guardada (arquivo interno, via PonteSessao). */
    private PonteProposta.Proposta lerPropostaAhri() {
        return PonteSessao.propostaAtual();
    }

    private void salvarPropostaAhri() {
        PonteSessao.salvarProposta();
    }

    /** Chegou proposta: selo na aba + toast discreto, sem roubar a tela. */
    private void propostaChegou() {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                pintarNav();
                if (telaAtual == 1) {
                    atualizarCartaoAhri();
                } else {
                    Toast.makeText(MainActivity.this,
                            "Chegou uma proposta da Ahri — veja em Revisar.",
                            Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private void confirmarRecusarAhri() {
        if (propostaAhri == null || !propostaAhri.aguardando()) return;
        new AlertDialog.Builder(this)
                .setTitle("Recusar a proposta?")
                .setMessage("Nada se move. A Ahri fica sabendo que você "
                        + "recusou quando consultar o estado.")
                .setPositiveButton("Recusar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        recusarPropostaAhri();
                    }
                })
                .setNegativeButton("Voltar", null)
                .show();
    }

    private void recusarPropostaAhri() {
        synchronized (this) {
            if (propostaAhri == null || !propostaAhri.aguardando()) return;
            propostaAhri.estado = PonteProposta.RECUSADA;
            propostaAhri.feitos = 0;
            propostaAhri.falhas.clear();
            propostaAhri.quando = System.currentTimeMillis();
            salvarPropostaAhri();
        }
        resultadoTitulo = "Proposta recusada";
        resultadoTexto = "Nada se moveu. A Ahri pode mandar outra depois.";
        pintarNav();
        atualizarRevisar(null, null);
    }

    /** Executa SÓ os marcados da proposta da Ahri, revalidando cada um. */
    private void executarPropostaAhri() {
        if (organizando || propostaAhri == null
                || !propostaAhri.aguardando()) return;
        final List<PonteProposta.Item> escolhidos =
                new ArrayList<PonteProposta.Item>();
        for (PonteProposta.Item item : propostaAhri.itens) {
            if (item.marcado) escolhidos.add(item);
        }
        if (escolhidos.isEmpty()) return;
        organizando = true;
        atualizarBotoesAhri();
        final Set<String> escopoSnapshot = new HashSet<String>(escopo);

        new Thread(new Runnable() {
            @Override public void run() {
                String leva = String.valueOf(System.currentTimeMillis());
                List<Movimento> feitos = new ArrayList<Movimento>();
                List<String> falhas = new ArrayList<String>();
                int itensFeitos = 0;
                for (PonteProposta.Item item : escolhidos) {
                    // Revalida na hora de mexer: escopo e disco de agora.
                    String problema = PonteProposta.validarItem(
                            item, raizArmazenamento(), escopoSnapshot);
                    if (problema != null) {
                        falhas.add(item.de + " — " + problema);
                        continue;
                    }
                    File origem = new File(raizArmazenamento(), item.de);
                    String erro;
                    if ("pasta-vazia".equals(item.acao)) {
                        // Remoção revisada: revalida o vazio na hora e
                        // registra cada pasta removida pro desfazer.
                        List<File> removidas = new ArrayList<File>();
                        erro = PonteProposta.removerPastaVazia(item,
                                raizArmazenamento(), escopoSnapshot,
                                removidas);
                        for (File removida : removidas) {
                            Movimento m = new Movimento();
                            m.leva = leva;
                            m.quando = System.currentTimeMillis();
                            m.origem = removida;
                            m.pastaVazia = true;
                            feitos.add(m);
                        }
                    } else if ("quarentena".equals(item.acao)) {
                        erro = mandarPraQuarentena(origem, item.de, leva, feitos);
                    } else if ("quarentena-pasta".equals(item.acao)) {
                        erro = mandarPastaPraQuarentena(
                                origem, item.de, leva, feitos);
                    } else {
                        File destinoDesejado =
                                new File(raizArmazenamento(), item.para);
                        File pai = destinoDesejado.getParentFile();
                        if (pai != null && !pai.isDirectory()
                                && !pai.mkdirs()) {
                            falhas.add(item.de + " — não criei a pasta do destino");
                            continue;
                        }
                        // Nunca sobrescreve: colisão ganha sufixo (1).
                        File destino = Organizador.nomeLivre(
                                pai, destinoDesejado.getName());
                        erro = moverArquivo(origem, destino);
                        if (erro == null) {
                            Movimento m = new Movimento();
                            m.leva = leva;
                            m.quando = System.currentTimeMillis();
                            m.origem = origem;
                            m.destino = destino;
                            feitos.add(m);
                        }
                    }
                    if (erro != null) {
                        falhas.add(item.de + " — " + erro);
                    } else {
                        itensFeitos++;
                        if ("pasta-vazia".equals(item.acao)
                                || "quarentena-pasta".equals(item.acao)) {
                            // Topo que saiu (removido ou quarentenado)
                            // sai do escopo salvo junto.
                            registrarRemocaoPastaTopo(item.de);
                        }
                    }
                }
                if (!feitos.isEmpty()) registrarMovimentos(feitos);
                final int totalFeitos = itensFeitos;
                final List<String> falhasFinal = falhas;
                synchronized (MainActivity.this) {
                    if (propostaAhri != null) {
                        propostaAhri.estado = PonteProposta.EXECUTADA;
                        propostaAhri.feitos = totalFeitos;
                        propostaAhri.falhas.clear();
                        propostaAhri.falhas.addAll(falhasFinal);
                        propostaAhri.quando = System.currentTimeMillis();
                        salvarPropostaAhri();
                    }
                }
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        organizando = false;
                        resultadoTitulo = totalFeitos == 1
                                ? "1 item da proposta feito"
                                : totalFeitos + " itens da proposta feitos";
                        StringBuilder txt = new StringBuilder(
                                "Do jeitinho que você aprovou. Dá pra desfazer "
                                + "a última leva, inclusive tirar da quarentena.");
                        if (!falhasFinal.isEmpty()) {
                            txt.append("\n\nNão consegui:");
                            for (String f : falhasFinal) {
                                txt.append("\n• ").append(f);
                            }
                        }
                        resultadoTexto = txt.toString();
                        pintarNav();
                        atualizarRevisar(null, null);
                    }
                });
            }
        }).start();
    }

    // -------------------------------------------------------- quarentena

    private File pastaQuarentena() {
        return new File(raizArmazenamento(), Quarentena.PASTA);
    }

    private synchronized List<Quarentena.Registro> lerRegistrosQuarentena() {
        try {
            File f = new File(getFilesDir(), QUARENTENA_META);
            if (!f.isFile()) return new ArrayList<Quarentena.Registro>();
            StringBuilder sb = new StringBuilder();
            BufferedReader r = new BufferedReader(new InputStreamReader(
                    new FileInputStream(f), StandardCharsets.UTF_8));
            String linha;
            while ((linha = r.readLine()) != null) sb.append(linha).append('\n');
            r.close();
            return Quarentena.desserializar(sb.toString());
        } catch (Exception e) {
            return new ArrayList<Quarentena.Registro>();
        }
    }

    private synchronized void salvarRegistrosQuarentena(
            List<Quarentena.Registro> registros) {
        try {
            Writer w = new OutputStreamWriter(new FileOutputStream(
                    new File(getFilesDir(), QUARENTENA_META), false),
                    StandardCharsets.UTF_8);
            w.write(Quarentena.serializar(registros));
            w.close();
        } catch (Exception ignorado) { }
    }

    private synchronized void removerRegistroQuarentena(String guardado) {
        List<Quarentena.Registro> registros = lerRegistrosQuarentena();
        List<Quarentena.Registro> restantes =
                new ArrayList<Quarentena.Registro>();
        for (Quarentena.Registro r : registros) {
            if (!r.guardado.equals(guardado)) restantes.add(r);
        }
        if (restantes.size() != registros.size()) {
            salvarRegistrosQuarentena(restantes);
        }
    }

    /**
     * Manda um arquivo pra quarentena registrando metadados e o
     * movimento (pra desfazer). Null = deu certo; senão o motivo.
     */
    private String mandarPraQuarentena(File origem, String originalRelativo,
                                       String leva, List<Movimento> feitos) {
        File dir = pastaQuarentena();
        if (!dir.isDirectory() && !dir.mkdirs()) {
            return "não criei a pasta da quarentena";
        }
        long tamanho = origem.length();
        File destino = Organizador.nomeLivre(dir, origem.getName());
        String erro = moverArquivo(origem, destino);
        if (erro != null) return erro;
        Quarentena.Registro registro = new Quarentena.Registro();
        registro.guardado = destino.getName();
        registro.original = originalRelativo;
        registro.quando = System.currentTimeMillis();
        registro.tamanho = tamanho;
        synchronized (this) {
            List<Quarentena.Registro> registros = lerRegistrosQuarentena();
            registros.add(registro);
            salvarRegistrosQuarentena(registros);
        }
        Movimento m = new Movimento();
        m.leva = leva;
        m.quando = System.currentTimeMillis();
        m.origem = origem;
        m.destino = destino;
        feitos.add(m);
        return null;
    }

    /**
     * Manda a pasta INTEIRA pra quarentena como um item só (v0.15),
     * ocultos e subpastas junto, registrando metadados (origem,
     * tamanho somado, marca de pasta) e o movimento pro desfazer.
     * Null = deu certo; senão o motivo.
     */
    private String mandarPastaPraQuarentena(File origem,
            String originalRelativo, String leva, List<Movimento> feitos) {
        File dir = pastaQuarentena();
        if (!dir.isDirectory() && !dir.mkdirs()) {
            return "não criei a pasta da quarentena";
        }
        PonteProposta.ResumoPasta resumo =
                PonteProposta.resumoPasta(origem);
        File destino = Organizador.nomeLivre(dir, origem.getName());
        String erro = Organizador.moverPasta(origem, destino);
        if (erro != null) return erro;
        Quarentena.Registro registro = new Quarentena.Registro();
        registro.guardado = destino.getName();
        registro.original = originalRelativo;
        registro.quando = System.currentTimeMillis();
        registro.tamanho = resumo.tamanho;
        registro.pasta = true;
        synchronized (this) {
            List<Quarentena.Registro> registros = lerRegistrosQuarentena();
            registros.add(registro);
            salvarRegistrosQuarentena(registros);
        }
        Movimento m = new Movimento();
        m.leva = leva;
        m.quando = System.currentTimeMillis();
        m.origem = origem;
        m.destino = destino;
        feitos.add(m);
        return null;
    }

    /** Toque longo -> Mandar pra quarentena, com confirmação antes. */
    private void confirmarQuarentenaLocal(final Item it) {
        new AlertDialog.Builder(this)
                .setTitle("Mandar pra quarentena?")
                .setMessage(it.nome + " sai daqui e espera na aba "
                        + "Quarentena. Dá pra restaurar num toque; apagar "
                        + "de vez só com sua digital.")
                .setPositiveButton("Mandar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        quarentenaLocal(it);
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void quarentenaLocal(final Item it) {
        if (organizando) return;
        organizando = true;
        new Thread(new Runnable() {
            @Override public void run() {
                String leva = String.valueOf(System.currentTimeMillis());
                List<Movimento> feitos = new ArrayList<Movimento>();
                String erro = mandarPraQuarentena(it.arquivo,
                        caminhoRelativo(it.arquivo), leva, feitos);
                if (erro == null) registrarMovimentos(feitos);
                final String erroFinal = erro;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        organizando = false;
                        Toast.makeText(MainActivity.this,
                                erroFinal == null
                                        ? it.nome + " foi pra quarentena."
                                        : "Não consegui: " + erroFinal,
                                Toast.LENGTH_LONG).show();
                        carregar();
                    }
                });
            }
        }).start();
    }

    /** Repinta a aba Quarentena a partir dos metadados. */
    private void carregarQuarentena() {
        quarentenaItens.clear();
        quarentenaItens.addAll(lerRegistrosQuarentena());
        Collections.sort(quarentenaItens,
                new Comparator<Quarentena.Registro>() {
                    @Override
                    public int compare(Quarentena.Registro a,
                                       Quarentena.Registro b) {
                        return a.quando > b.quando ? -1 : 1; // recentes primeiro
                    }
                });
        quarentenaAdapter.notifyDataSetChanged();
        long total = 0;
        for (Quarentena.Registro r : quarentenaItens) total += r.tamanho;
        quarentenaStatus.setText(quarentenaItens.isEmpty() ? ""
                : quarentenaItens.size()
                        + (quarentenaItens.size() == 1 ? " item" : " itens")
                        + " · " + formatarTamanho(total));
        quarentenaVazio.setVisibility(
                quarentenaItens.isEmpty() ? View.VISIBLE : View.GONE);
        botaoEsvaziarQuarentena.setVisibility(
                quarentenaItens.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** Restaurar: um toque, volta pra origem, nunca sobrescreve. */
    private void restaurarRegistro(final Quarentena.Registro registro) {
        if (organizando) return;
        organizando = true;
        new Thread(new Runnable() {
            @Override public void run() {
                File guardado = new File(pastaQuarentena(), registro.guardado);
                File destinoDesejado =
                        new File(raizArmazenamento(), registro.original);
                File pai = destinoDesejado.getParentFile();
                String erro = null;
                if (pai != null && !pai.isDirectory() && !pai.mkdirs()) {
                    erro = "não recriei a pasta de origem";
                } else {
                    File destino = Organizador.nomeLivre(
                            pai, destinoDesejado.getName());
                    erro = guardado.isDirectory()
                            ? Organizador.moverPasta(guardado, destino)
                            : moverArquivo(guardado, destino);
                    if (erro == null) registrarVoltaPastaTopo(destino);
                }
                if (erro == null) removerRegistroQuarentena(registro.guardado);
                final String erroFinal = erro;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        organizando = false;
                        Toast.makeText(MainActivity.this,
                                erroFinal == null
                                        ? registro.nomeOriginal() + " voltou pra "
                                                + (registro.pastaOriginal().isEmpty()
                                                        ? "raiz"
                                                        : registro.pastaOriginal())
                                                + "."
                                        : "Não consegui restaurar: " + erroFinal,
                                Toast.LENGTH_LONG).show();
                        carregarQuarentena();
                    }
                });
            }
        }).start();
    }

    /** Apagar de vez: confirmação mostrando nome/tamanho + digital. */
    private void confirmarApagarRegistro(final Quarentena.Registro registro) {
        new AlertDialog.Builder(this)
                .setTitle("Apagar de vez?")
                .setMessage(registro.nomeOriginal() + " ("
                        + formatarTamanho(registro.tamanho) + "), vindo de "
                        + registro.original + ". Isso não tem volta e pede "
                        + "sua digital.")
                .setPositiveButton("Continuar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        autenticar("Apagar de vez",
                                registro.nomeOriginal(),
                                "Apagar " + registro.nomeOriginal() + " ("
                                        + formatarTamanho(registro.tamanho)
                                        + ") pra sempre, sem volta.",
                                new Runnable() {
                                    @Override public void run() {
                                        apagarRegistro(registro);
                                    }
                                });
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void apagarRegistro(final Quarentena.Registro registro) {
        new Thread(new Runnable() {
            @Override public void run() {
                File guardado = new File(pastaQuarentena(), registro.guardado);
                // Pasta guardada apaga a árvore inteira — só aqui,
                // depois da digital do Lucas.
                boolean apagou = Organizador.apagarArvore(guardado);
                if (apagou) removerRegistroQuarentena(registro.guardado);
                final boolean ok = apagou;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        Toast.makeText(MainActivity.this,
                                ok ? registro.nomeOriginal() + " apagado de vez."
                                        : "Não consegui apagar.",
                                Toast.LENGTH_LONG).show();
                        carregarQuarentena();
                    }
                });
            }
        }).start();
    }

    /** Esvaziar: confirmação com o total + digital. */
    private void confirmarEsvaziarQuarentena() {
        final List<Quarentena.Registro> registros = lerRegistrosQuarentena();
        if (registros.isEmpty()) return;
        long total = 0;
        for (Quarentena.Registro r : registros) total += r.tamanho;
        final String resumo = registros.size()
                + (registros.size() == 1 ? " arquivo" : " arquivos")
                + " · " + formatarTamanho(total);
        new AlertDialog.Builder(this)
                .setTitle("Esvaziar a quarentena?")
                .setMessage(resumo + " apagados de vez, sem volta. "
                        + "Isso pede sua digital.")
                .setPositiveButton("Continuar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        autenticar("Esvaziar a quarentena", resumo,
                                "Apagar " + resumo + " pra sempre, sem volta.",
                                new Runnable() {
                                    @Override public void run() {
                                        esvaziarQuarentena(registros);
                                    }
                                });
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void esvaziarQuarentena(
            final List<Quarentena.Registro> registros) {
        new Thread(new Runnable() {
            @Override public void run() {
                int apagados = 0;
                for (Quarentena.Registro r : registros) {
                    File guardado = new File(pastaQuarentena(), r.guardado);
                    if (Organizador.apagarArvore(guardado)) {
                        apagados++;
                        removerRegistroQuarentena(r.guardado);
                    }
                }
                final int total = apagados;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        Toast.makeText(MainActivity.this,
                                total == 1 ? "1 arquivo apagado de vez."
                                        : total + " arquivos apagados de vez.",
                                Toast.LENGTH_LONG).show();
                        carregarQuarentena();
                    }
                });
            }
        }).start();
    }

    // ------------------------------------------------- Ponte com a Ahri

    /** Cartão da ponte no topo dos Ajustes: status, código e ligar/desligar. */
    private LinearLayout montarCartaoPonte() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(vidro());
        card.setPadding(dp(13), dp(10), dp(13), dp(10));

        card.addView(texto("Ponte com a Ahri", 14.5f, BRANCO, true));
        ponteStatus = texto("", 12, MUTED, false);
        ponteStatus.setPadding(0, dp(3), 0, 0);
        card.addView(ponteStatus);
        ponteUltimaVisita = texto("", 11.5f, MUTED, false);
        ponteUltimaVisita.setPadding(0, dp(2), 0, 0);
        card.addView(ponteUltimaVisita);

        ponteCodigo = texto("", 16, AMBAR, true);
        ponteCodigo.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        ponteCodigo.setTextIsSelectable(true);
        ponteCodigo.setPadding(0, dp(8), 0, dp(2));
        card.addView(ponteCodigo);
        card.addView(texto("Código de pareamento — passe pra Ahri no chat.",
                11.5f, MUTED, false));

        LinearLayout botoesCodigo = new LinearLayout(this);
        botoesCodigo.setOrientation(LinearLayout.HORIZONTAL);
        TextView copiar = botaoFantasma("Copiar código");
        copiar.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClipboardManager cm = (ClipboardManager)
                        getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText(
                            "Código de pareamento", codigoPareamento()));
                    Toast.makeText(MainActivity.this, "Código copiado.",
                            Toast.LENGTH_SHORT).show();
                }
            }
        });
        botoesCodigo.addView(copiar, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView novo = botaoFantasma("Gerar novo código");
        novo.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmarNovoCodigo(); }
        });
        LinearLayout.LayoutParams novoLp = lp(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        novoLp.leftMargin = dp(8);
        botoesCodigo.addView(novo, novoLp);
        card.addView(botoesCodigo, margemTopo(8));

        botaoPonte = botaoPrincipal("Ligar ponte");
        botaoPonte.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (ponteLigada()) desligarPonte("Ponte desligada.");
                else pedirParaLigarPonte();
            }
        });
        card.addView(botaoPonte, margemTopo(8));

        // Chavinha do mover direto (v0.7): padrão desligada, ligar
        // pede digital, desligar é livre — a permissão é do Lucas.
        LinearLayout linhaChavinha = new LinearLayout(this);
        linhaChavinha.setOrientation(LinearLayout.HORIZONTAL);
        linhaChavinha.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout textosChavinha = new LinearLayout(this);
        textosChavinha.setOrientation(LinearLayout.VERTICAL);
        textosChavinha.addView(texto(
                "Ahri pode mover/renomear sem revisão", 13f, BRANCO, true));
        textosChavinha.addView(texto(
                "Ligar pede sua digital. Quarentena continua revisando "
                + "e apagar continua pedindo digital.",
                11.5f, MUTED, false));
        linhaChavinha.addView(textosChavinha,
                new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        interruptorMoverDireto = new Switch(this);
        interruptorMoverDireto.setChecked(PonteSessao.moverDiretoLigado());
        interruptorMoverDireto.setOnCheckedChangeListener(
                new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton botao,
                                                 boolean ligado) {
                        alternarMoverDireto(ligado);
                    }
                });
        linhaChavinha.addView(interruptorMoverDireto);
        card.addView(linhaChavinha, margemTopo(10));
        return card;
    }

    /**
     * A chavinha do mover direto. Ligar é ampliar a permissão da
     * Ahri, então pede digital (fluxo blindado; cancelar não muda
     * nada, porque a chavinha volta pra desligada antes de pedir).
     * Desligar é reduzir: livre, na hora.
     */
    private void alternarMoverDireto(boolean ligar) {
        if (atualizandoChavinha) return;
        if (!ligar) {
            PonteSessao.setMoverDireto(false);
            Toast.makeText(this,
                    "Mover direto desligado. Tudo volta a revisar.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        // Volta pra desligada já: só acende depois da digital.
        atualizandoChavinha = true;
        interruptorMoverDireto.setChecked(false);
        atualizandoChavinha = false;
        autenticar("Mover sem revisão",
                "A Ahri move e renomeia direto",
                "Com a chavinha ligada, a Ahri move e renomeia arquivos "
                + "das pastas autorizadas sem passar pela aba Revisar "
                + "(desfazer continua valendo). Mandar pra quarentena "
                + "continua revisando, e apagar de vez continua pedindo "
                + "sua digital. Desligar a chavinha é livre, quando quiser.",
                new Runnable() {
                    @Override public void run() {
                        PonteSessao.setMoverDireto(true);
                        atualizarUiPonte();
                        Toast.makeText(MainActivity.this,
                                "Mover direto ligado.",
                                Toast.LENGTH_SHORT).show();
                    }
                });
    }

    /** O código guardado; na primeira vez, gera e guarda. */
    private String codigoPareamento() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        String codigo = prefs.getString(PREF_CODIGO, null);
        if (codigo == null || codigo.isEmpty()) {
            codigo = PonteProtocolo.gerarCodigo(new SecureRandom());
            prefs.edit().putString(PREF_CODIGO, codigo).apply();
        }
        return codigo;
    }

    private void confirmarNovoCodigo() {
        new AlertDialog.Builder(this)
                .setTitle("Gerar novo código?")
                .setMessage("O código atual para de valer na hora. "
                        + "Você vai precisar passar o novo pra Ahri no chat.")
                .setPositiveButton("Gerar novo", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                                .putString(PREF_CODIGO, PonteProtocolo
                                        .gerarCodigo(new SecureRandom()))
                                .apply();
                        atualizarUiPonte();
                        Toast.makeText(MainActivity.this,
                                "Código novo gerado.", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private boolean ponteLigada() {
        return PonteSessao.ligada();
    }

    private long ponteRestanteMin() {
        return PonteSessao.restanteMin();
    }

    private void pedirParaLigarPonte() {
        autenticar("Ligar a ponte", "Sessão de 30 minutos com a Ahri",
                "Com a ponte ligada, a Ahri consegue pedir a lista das "
                        + "pastas autorizadas e mandar propostas pra aba "
                        + "Revisar, pela sua rede do Tailscale. Proposta só "
                        + "anda com seu sim; mover/renomear direto, só com "
                        + "a chavinha ligada. Ela desliga sozinha em 30 "
                        + "minutos, e você pode desligar quando quiser.",
                new Runnable() {
                    @Override public void run() { ligarPonte(); }
                });
    }

    private void ligarPonte() {
        codigoPareamento(); // garante que existe código antes de abrir a porta
        // Notificação é o trato do serviço em primeiro plano: pede a
        // permissão na primeira vez, mas liga mesmo se ele negar
        // (a notificação só fica oculta; a ponte funciona igual).
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                    new String[]{Manifest.permission.POST_NOTIFICATIONS}, 61);
        }
        PonteService.ligar(this);
        Toast.makeText(this, "Ligando a ponte...", Toast.LENGTH_SHORT).show();
    }

    private void desligarPonte(String aviso) {
        PonteService.desligar(this);
        atualizarUiPonte();
        if (aviso != null) {
            Toast.makeText(this, aviso, Toast.LENGTH_SHORT).show();
        }
    }

    /** Status do cartão nos Ajustes + selo curto na tela principal. */
    private void atualizarUiPonte() {
        boolean ligada = ponteLigada();
        if (ponteStatus != null) {
            if (ligada) {
                String ate = new SimpleDateFormat("HH:mm",
                        new Locale("pt", "BR")).format(
                        new Date(PonteSessao.ateMs()));
                PonteServidor servidor = PonteSessao.servidor();
                ponteStatus.setText("Ligada até " + ate + " · restam "
                        + ponteRestanteMin() + " min. Pode trocar de app: "
                        + "a ponte fica ligada até o prazo."
                        + (servidor != null
                                && !servidor.tailscaleDetectado()
                                ? " Tailscale não detectado neste aparelho." : ""));
            } else {
                ponteStatus.setText("Desligada. Ligar pede sua digital "
                        + "e dura 30 minutos.");
            }
            PonteServidor ultimo = PonteSessao.ultimoServidor();
            if (ultimo != null && ultimo.ultimaVisitaMs() > 0) {
                String hora = new SimpleDateFormat("HH:mm",
                        new Locale("pt", "BR")).format(
                        new Date(ultimo.ultimaVisitaMs()));
                ponteUltimaVisitaTexto = "Última visita: " + hora
                        + (ultimo.ultimaAceita()
                                ? " · aceita"
                                : " · recusada (" + ultimo.ultimaOrigem() + ")");
            }
            if (ponteUltimaVisita != null) {
                ponteUltimaVisita.setText(ponteUltimaVisitaTexto != null
                        ? ponteUltimaVisitaTexto
                        : "Última visita: nenhuma ainda.");
            }
            ponteCodigo.setText(codigoPareamento());
            botaoPonte.setText(ligada ? "Desligar ponte" : "Ligar ponte");
            if (interruptorMoverDireto != null) {
                atualizandoChavinha = true;
                interruptorMoverDireto.setChecked(
                        PonteSessao.moverDiretoLigado());
                atualizandoChavinha = false;
            }
        }
        if (seloPonte != null) {
            seloPonte.setVisibility(ligada ? View.VISIBLE : View.GONE);
            if (ligada) {
                seloPonte.setText("Ponte ligada · " + ponteRestanteMin() + " min");
                seloPonte.setTextColor(VERDE);
            }
        }
    }

    // ------------------------------------------------- Ajustes: o escopo

    private void carregarPastasTopo() { carregarPastasTopo(null); }

    private void carregarPastasTopo(final Runnable aoTerminar) {
        new Thread(new Runnable() {
            @Override public void run() {
                final List<File> resultado = new ArrayList<File>();
                File[] filhos = raizArmazenamento().listFiles();
                if (filhos != null) {
                    for (File f : filhos) {
                        if (f.isDirectory() && !f.getName().startsWith(".")) {
                            resultado.add(f);
                        }
                    }
                }
                Collections.sort(resultado, new Comparator<File>() {
                    @Override public int compare(File a, File b) {
                        return String.CASE_INSENSITIVE_ORDER.compare(
                                a.getName(), b.getName());
                    }
                });
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        pastasTopo.clear();
                        pastasTopo.addAll(resultado);
                        pastaAdapter.notifyDataSetChanged();
                        if (aoTerminar != null) aoTerminar.run();
                    }
                });
            }
        }).start();
    }

    private void alternarEscopo(final String nomePasta, boolean ligar,
                               final Switch interruptor) {
        if (!ligar) {
            // Reduzir o escopo nunca pede autenticação.
            escopo.remove(nomePasta);
            salvarEscopo();
            Toast.makeText(this, nomePasta + " saiu do escopo.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        // Ampliar exige digital/credencial: volta o interruptor até confirmar.
        interruptor.setOnCheckedChangeListener(null);
        interruptor.setChecked(false);
        autenticarParaAmpliar(nomePasta, new Runnable() {
            @Override public void run() {
                escopo.add(nomePasta);
                salvarEscopo();
                pastaAdapter.notifyDataSetChanged();
                Toast.makeText(MainActivity.this,
                        nomePasta + " entrou no escopo.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private boolean podeAutenticar() {
        if (Build.VERSION.SDK_INT >= 30) {
            BiometricManager bm = (BiometricManager)
                    getSystemService(Context.BIOMETRIC_SERVICE);
            if (bm == null) return false;
            return bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK
                    | BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                    == BiometricManager.BIOMETRIC_SUCCESS;
        }
        if (Build.VERSION.SDK_INT >= 28) {
            android.app.KeyguardManager km = (android.app.KeyguardManager)
                    getSystemService(Context.KEYGUARD_SERVICE);
            return km != null && km.isDeviceSecure();
        }
        return false;
    }

    private void autorizarTodas() {
        if (!temAcessoTotal()) {
            Toast.makeText(this, "Libere o acesso a todos os arquivos primeiro.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        carregarPastasTopo(new Runnable() {
            @Override public void run() {
                final Set<String> todas = new HashSet<String>();
                for (File f : pastasTopo) todas.add(f.getName());
                if (todas.isEmpty()) {
                    Toast.makeText(MainActivity.this,
                            "Nenhuma pasta encontrada na raiz.",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                if (escopo.containsAll(todas)) {
                    Toast.makeText(MainActivity.this,
                            "Todas as pastas já estão autorizadas.",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                autenticar("Autorizar todas as pastas",
                        "Todas as pastas da raiz entram no escopo",
                        "O organizador poderá propor organização em todas elas, "
                                + "sempre com lista e seu sim antes. Você pode "
                                + "desligar qualquer uma quando quiser.",
                        new Runnable() {
                            @Override public void run() {
                                escopo.addAll(todas);
                                salvarEscopo();
                                pastaAdapter.notifyDataSetChanged();
                                Toast.makeText(MainActivity.this,
                                        "Todas as pastas entraram no escopo.",
                                        Toast.LENGTH_SHORT).show();
                            }
                        });
            }
        });
    }

    private void autenticarParaAmpliar(final String nomePasta, final Runnable aoConfirmar) {
        autenticar("Ampliar o escopo", "Autorizar a pasta " + nomePasta,
                "A pasta " + nomePasta + " entra na área onde o organizador "
                        + "poderá agir, sempre com lista e seu sim antes. "
                        + "Você pode desligar quando quiser.",
                aoConfirmar);
    }

    /** Confirmação explícita: plano B quando não há digital/credencial
     *  disponível — ou quando o prompt de digital falha por qualquer motivo. */
    private void dialogoDeConfirmacao(final String titulo, final String descricao,
                                      final Runnable aoConfirmar) {
        new AlertDialog.Builder(this)
                .setTitle(titulo + "?")
                .setMessage(descricao)
                .setPositiveButton("Confirmar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        aoConfirmar.run();
                    }
                })
                .setNegativeButton("Cancelar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        pastaAdapter.notifyDataSetChanged();
                    }
                })
                .show();
    }

    private void autenticar(final String titulo, final String subtitulo,
                            final String descricao, final Runnable aoConfirmar) {
        boolean pode;
        try {
            pode = podeAutenticar();
        } catch (RuntimeException e) {
            pode = false;
        }
        if (!pode) {
            // Sem digital/credencial disponível: confirmação explícita.
            dialogoDeConfirmacao(titulo, descricao, aoConfirmar);
            return;
        }

        try {
            BiometricPrompt.Builder builder = new BiometricPrompt.Builder(this)
                    .setTitle(titulo)
                    .setSubtitle(subtitulo)
                    .setDescription(descricao);
            if (Build.VERSION.SDK_INT >= 30) {
                builder.setAllowedAuthenticators(
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                                | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
            } else {
                // API 28–29
                builder.setDeviceCredentialAllowed(true);
            }
            builder.build().authenticate(new CancellationSignal(), getMainExecutor(),
                    new BiometricPrompt.AuthenticationCallback() {
                        @Override
                        public void onAuthenticationSucceeded(
                                BiometricPrompt.AuthenticationResult resultado) {
                            aoConfirmar.run();
                        }

                        @Override
                        public void onAuthenticationError(int codigo, CharSequence msg) {
                            Toast.makeText(MainActivity.this,
                                    "Não confirmado. Nada mudou.", Toast.LENGTH_SHORT).show();
                            pastaAdapter.notifyDataSetChanged();
                        }
                    });
        } catch (RuntimeException e) {
            // Blindagem (bug da v0.3): sem USE_BIOMETRIC no manifesto, o
            // authenticate() lançava SecurityException e crashava na hora.
            // A permissão entrou no manifesto; se algo ainda falhar aqui,
            // cai pra confirmação explícita em vez de derrubar o app.
            dialogoDeConfirmacao(titulo, descricao, aoConfirmar);
        }
    }

    // ------------------------------------------------------------ formatação

    static String formatarTamanho(long bytes) {
        if (bytes < 1024) return bytes + " B";
        String[] unidades = {"KB", "MB", "GB", "TB"};
        double v = bytes;
        int u = -1;
        while (v >= 1024 && u < unidades.length - 1) { v /= 1024; u++; }
        String num = String.format(new Locale("pt", "BR"), "%.1f", v);
        if (num.endsWith(",0")) num = num.substring(0, num.length() - 2);
        return num + " " + unidades[u];
    }

    static String tipoAmigavel(Item it) {
        if (it.pasta) return "Pasta";
        String nome = it.nome.toLowerCase(Locale.ROOT);
        if (nome.endsWith(".pdf")) return "PDF";
        if (nome.endsWith(".jpg") || nome.endsWith(".jpeg") || nome.endsWith(".png")
                || nome.endsWith(".webp") || nome.endsWith(".gif")) return "Imagem";
        if (nome.endsWith(".mp4") || nome.endsWith(".mkv")
                || nome.endsWith(".webm")) return "Vídeo";
        if (nome.endsWith(".mp3") || nome.endsWith(".m4a") || nome.endsWith(".ogg")
                || nome.endsWith(".wav") || nome.endsWith(".flac")) return "Áudio";
        if (nome.endsWith(".apk")) return "APK";
        if (nome.endsWith(".zip") || nome.endsWith(".rar")
                || nome.endsWith(".7z")) return "Compactado";
        if (nome.endsWith(".xlsx") || nome.endsWith(".csv")) return "Planilha";
        if (nome.endsWith(".docx") || nome.endsWith(".odt")
                || nome.endsWith(".doc")) return "Documento";
        if (nome.endsWith(".txt") || nome.endsWith(".md")) return "Texto";
        return "Arquivo";
    }

    private TextView selo(boolean autorizada) {
        TextView s = texto(autorizada ? "autorizada" : "fora do escopo",
                10.5f, autorizada ? VERDE : MUTED, true);
        GradientDrawable fundo = new GradientDrawable();
        fundo.setCornerRadius(dp(999));
        fundo.setColor(Color.argb(70, 10, 32, 58));
        fundo.setStroke(dp(1), autorizada
                ? Color.argb(140, 143, 230, 182)
                : Color.argb(90, 160, 195, 255));
        s.setBackground(fundo);
        s.setPadding(dp(8), dp(3), dp(8), dp(3));
        return s;
    }

    private class ItemAdapter extends BaseAdapter {
        private final SimpleDateFormat data =
                new SimpleDateFormat("dd/MM/yyyy", new Locale("pt", "BR"));

        @Override public int getCount() { return itensVisiveis.size(); }
        @Override public Object getItem(int pos) { return itensVisiveis.get(pos); }
        @Override public long getItemId(int pos) { return pos; }

        @Override
        public View getView(int pos, View convertView, ViewGroup parent) {
            Item it = itensVisiveis.get(pos);
            boolean naRaiz = pilha.size() == 1;
            LinearLayout linha = new LinearLayout(MainActivity.this);
            linha.setOrientation(LinearLayout.HORIZONTAL);
            linha.setGravity(Gravity.CENTER_VERTICAL);
            linha.setBackground(vidro());
            linha.setPadding(dp(13), dp(12), dp(13), dp(12));

            LinearLayout textos = new LinearLayout(MainActivity.this);
            textos.setOrientation(LinearLayout.VERTICAL);
            TextView nome = texto(it.nome, 14, BRANCO, true);
            nome.setSingleLine(true);
            nome.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            textos.addView(nome);
            String detalhe = tipoAmigavel(it);
            if (it.pasta && it.itensDentro >= 0) {
                detalhe += it.itensDentro == 0 ? " · vazia"
                        : " · " + it.itensDentro
                                + (it.itensDentro == 1 ? " item" : " itens");
            }
            if (!it.pasta) detalhe += " · " + formatarTamanho(it.tamanho);
            if (it.modificado > 0) {
                detalhe += " · " + data.format(new Date(it.modificado));
            }
            textos.addView(texto(detalhe, 11.5f, MUTED, false));
            linha.addView(textos, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            // Na raiz, cada pasta mostra se está no escopo da Ahri.
            if (naRaiz && it.pasta) {
                linha.addView(selo(escopo.contains(it.nome)));
            }
            if (it.pasta) {
                TextView seta = texto("›", 20, AMBAR, true);
                seta.setPadding(dp(8), 0, dp(2), 0);
                linha.addView(seta);
            }
            return linha;
        }
    }


    private class PropostaAdapter extends BaseAdapter {
        @Override public int getCount() { return propostas.size(); }
        @Override public Object getItem(int pos) { return propostas.get(pos); }
        @Override public long getItemId(int pos) { return pos; }

        @Override
        public View getView(int pos, View convertView, ViewGroup parent) {
            final Proposta pr = propostas.get(pos);
            LinearLayout linha = new LinearLayout(MainActivity.this);
            linha.setOrientation(LinearLayout.HORIZONTAL);
            linha.setGravity(Gravity.CENTER_VERTICAL);
            linha.setBackground(vidro());
            linha.setPadding(dp(10), dp(9), dp(13), dp(9));

            final CheckBox caixa = new CheckBox(MainActivity.this);
            caixa.setChecked(pr.marcado);
            caixa.setOnCheckedChangeListener(
                    new CompoundButton.OnCheckedChangeListener() {
                        @Override
                        public void onCheckedChanged(CompoundButton botao,
                                                     boolean ligado) {
                            pr.marcado = ligado;
                            atualizarRevisar(null, null);
                        }
                    });
            linha.addView(caixa);

            LinearLayout textos = new LinearLayout(MainActivity.this);
            textos.setOrientation(LinearLayout.VERTICAL);
            TextView nome = texto(pr.origem.getName(), 13.5f, BRANCO, true);
            nome.setSingleLine(true);
            nome.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            textos.addView(nome);
            if (pr.pastaVazia) {
                nome.setText("Pasta vazia: " + pr.relativo);
                textos.addView(texto(pr.relativo + " → Remover",
                        11.5f, MUTED, false));
            } else {
                textos.addView(texto(formatarTamanho(pr.tamanho) + " · "
                                + pr.pastaAutorizada + " → "
                                + pr.pastaAutorizada + "/" + pr.categoria,
                        11.5f, MUTED, false));
            }
            linha.addView(textos, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            return linha;
        }
    }


    private class QuarentenaAdapter extends BaseAdapter {
        private final SimpleDateFormat dataHora =
                new SimpleDateFormat("dd/MM/yyyy HH:mm", new Locale("pt", "BR"));

        @Override public int getCount() { return quarentenaItens.size(); }
        @Override public Object getItem(int pos) { return quarentenaItens.get(pos); }
        @Override public long getItemId(int pos) { return pos; }

        @Override
        public View getView(int pos, View convertView, ViewGroup parent) {
            final Quarentena.Registro registro = quarentenaItens.get(pos);
            LinearLayout linha = new LinearLayout(MainActivity.this);
            linha.setOrientation(LinearLayout.VERTICAL);
            linha.setBackground(vidro());
            linha.setPadding(dp(13), dp(10), dp(13), dp(10));

            TextView nome = texto((registro.pasta ? "Pasta inteira: " : "")
                    + registro.nomeOriginal(), 13.5f, BRANCO, true);
            nome.setSingleLine(true);
            nome.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            linha.addView(nome);
            linha.addView(texto("de " + registro.original + " · "
                            + formatarTamanho(registro.tamanho) + " · "
                            + dataHora.format(new Date(registro.quando)),
                    11.5f, MUTED, false));

            LinearLayout botoes = new LinearLayout(MainActivity.this);
            botoes.setOrientation(LinearLayout.HORIZONTAL);
            TextView restaurar = botaoFantasma("Restaurar");
            restaurar.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    restaurarRegistro(registro);
                }
            });
            botoes.addView(restaurar, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView apagar = botaoFantasma("Apagar de vez");
            apagar.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    confirmarApagarRegistro(registro);
                }
            });
            LinearLayout.LayoutParams apagarLp = lp(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            apagarLp.leftMargin = dp(8);
            botoes.addView(apagar, apagarLp);
            linha.addView(botoes, margemTopo(8));
            return linha;
        }
    }

    private class PastaAdapter extends BaseAdapter {
        @Override public int getCount() { return pastasTopo.size(); }
        @Override public Object getItem(int pos) { return pastasTopo.get(pos); }
        @Override public long getItemId(int pos) { return pos; }

        @Override
        public View getView(int pos, View convertView, ViewGroup parent) {
            final File pasta = pastasTopo.get(pos);
            LinearLayout linha = new LinearLayout(MainActivity.this);
            linha.setOrientation(LinearLayout.HORIZONTAL);
            linha.setGravity(Gravity.CENTER_VERTICAL);
            linha.setBackground(vidro());
            linha.setPadding(dp(13), dp(10), dp(13), dp(10));

            LinearLayout textos = new LinearLayout(MainActivity.this);
            textos.setOrientation(LinearLayout.VERTICAL);
            TextView nome = texto(pasta.getName(), 13.5f, BRANCO, true);
            nome.setSingleLine(true);
            nome.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            textos.addView(nome);
            textos.addView(texto(escopo.contains(pasta.getName())
                            ? "A Ahri pode agir aqui" : "Fora do escopo da Ahri",
                    11.5f, MUTED, false));
            linha.addView(textos, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            final Switch interruptor = new Switch(MainActivity.this);
            interruptor.setChecked(escopo.contains(pasta.getName()));
            interruptor.setOnCheckedChangeListener(
                    new CompoundButton.OnCheckedChangeListener() {
                        @Override
                        public void onCheckedChanged(CompoundButton botao,
                                                     boolean ligado) {
                            alternarEscopo(pasta.getName(), ligado, interruptor);
                        }
                    });
            linha.addView(interruptor);
            return linha;
        }
    }
}

package com.lucas.arquivosdaraposa;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * A ponte morando num serviço em primeiro plano (v0.6.1).
 *
 * Por que a notificação: é o trato do Android — um serviço que
 * continua trabalhando com a tela apagada ou outro app na frente
 * precisa se anunciar numa notificação discreta. Em troca, o
 * sistema não mata o processo no meio da sessão (era o sintoma:
 * proposta chegou, depois os chamados pararam de alcançar o app
 * com o cartão dizendo "ligada"). A sessão continua sendo de
 * 30 minutos com digital pra ligar; só o prazo, o botão Desligar
 * (Ajustes ou na própria notificação) ou forçar parada encerram.
 */
public class PonteService extends Service {

    static final String ACAO_LIGAR = "com.lucas.arquivosdaraposa.PONTE_LIGAR";
    static final String ACAO_DESLIGAR =
            "com.lucas.arquivosdaraposa.PONTE_DESLIGAR";
    private static final String CANAL = "ponte";
    private static final int NOTIFICACAO_ID = 61;
    static final long DURACAO_MS = 30L * 60L * 1000L;

    private final Handler relogio = new Handler(Looper.getMainLooper());
    private final Runnable expirou = new Runnable() {
        @Override public void run() { encerrar(); }
    };

    /** Liga a ponte (chamar com o app na frente, após a digital). */
    static void ligar(Context contexto) {
        Intent i = new Intent(contexto, PonteService.class);
        i.setAction(ACAO_LIGAR);
        if (Build.VERSION.SDK_INT >= 26) {
            contexto.startForegroundService(i);
        } else {
            contexto.startService(i);
        }
    }

    /** Desliga a ponte de onde estiver (Ajustes ou notificação). */
    static void desligar(Context contexto) {
        Intent i = new Intent(contexto, PonteService.class);
        i.setAction(ACAO_DESLIGAR);
        try {
            contexto.startService(i);
        } catch (Exception ignorado) {
            // Serviço já morto: garante o estado desligado mesmo assim.
            PonteSessao.desligar();
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        PonteSessao.init(this);
        criarCanal();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String acao = intent != null ? intent.getAction() : null;
        if (ACAO_DESLIGAR.equals(acao)) {
            encerrar();
            return START_NOT_STICKY;
        }
        // LIGAR: primeiro plano já, com a notificação do trato —
        // o Android exige isso em poucos segundos do start.
        long ate = System.currentTimeMillis() + DURACAO_MS;
        try {
            Notification notificacao = montarNotificacao(ate);
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICACAO_ID, notificacao,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(NOTIFICACAO_ID, notificacao);
            }
        } catch (Exception e) {
            // Sem primeiro plano não há ponte confiável: avisa e sai,
            // sem crash e sem fingir que ligou.
            Toast.makeText(this, "Não consegui ligar a ponte. Tente de novo.",
                    Toast.LENGTH_LONG).show();
            PonteSessao.desligar();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (PonteSessao.ligada()) {
            // Já estava ligada: só renova o prazo e a notificação.
            PonteSessao.registrarLigada(PonteSessao.servidor(), ate);
            agendarExpiracao();
            return START_NOT_STICKY;
        }
        final PonteServidor servidor = new PonteServidor(PonteSessao.fonte());
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    servidor.iniciar();
                    PonteSessao.registrarLigada(servidor, ate);
                    relogio.post(new Runnable() {
                        @Override public void run() {
                            agendarExpiracao();
                            Toast.makeText(PonteService.this,
                                    servidor.tailscaleDetectado()
                                            ? "Ponte ligada por 30 minutos."
                                            : "Ponte ligada, mas o Tailscale "
                                                    + "não foi detectado.",
                                    Toast.LENGTH_LONG).show();
                        }
                    });
                } catch (final Exception e) {
                    relogio.post(new Runnable() {
                        @Override public void run() {
                            Toast.makeText(PonteService.this,
                                    "Não consegui ligar a ponte. Tente de novo.",
                                    Toast.LENGTH_LONG).show();
                            encerrar();
                        }
                    });
                }
            }
        }, "ponte-liga").start();
        return START_NOT_STICKY;
    }

    private void agendarExpiracao() {
        relogio.removeCallbacks(expirou);
        long falta = PonteSessao.ateMs() - System.currentTimeMillis();
        relogio.postDelayed(expirou, Math.max(0, falta));
    }

    /** Prazo, botão ou notificação: fecha a portinha e some. */
    private void encerrar() {
        relogio.removeCallbacks(expirou);
        PonteSessao.desligar();
        stopForeground(true);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        relogio.removeCallbacks(expirou);
        // Se o sistema derrubar o serviço, a sessão cai junto —
        // nunca fica "ligada" só no cartão.
        PonteSessao.desligar();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null; // ninguém se liga: estado vive no PonteSessao
    }

    // ------------------------------------------------------- notificação

    private void criarCanal() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager)
                getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || nm.getNotificationChannel(CANAL) != null) return;
        NotificationChannel canal = new NotificationChannel(CANAL,
                "Ponte com a Ahri", NotificationManager.IMPORTANCE_LOW);
        canal.setDescription("Avisa enquanto a ponte com a Ahri "
                + "está ligada, e deixa desligar por aqui.");
        canal.setShowBadge(false);
        nm.createNotificationChannel(canal);
    }

    private Notification montarNotificacao(long ateMs) {
        String ate = new SimpleDateFormat("HH:mm", new Locale("pt", "BR"))
                .format(new Date(ateMs));
        Intent abrir = new Intent(this, MainActivity.class);
        abrir.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= 23
                        ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent toque = PendingIntent.getActivity(this, 0, abrir, flags);

        Intent desligar = new Intent(this, PonteService.class);
        desligar.setAction(ACAO_DESLIGAR);
        PendingIntent acaoDesligar = PendingIntent.getService(
                this, 1, desligar, flags);

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CANAL)
                : new Notification.Builder(this);
        return b.setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("Ponte com a Ahri ligada até " + ate)
                .setContentText("Pode trocar de app: ela fica ligada "
                        + "até o prazo.")
                .setContentIntent(toque)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(new Notification.Action.Builder(
                        null, "Desligar", acaoDesligar).build())
                .build();
    }
}

package com.lucas.arquivosdaraposa;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.List;

/**
 * Ponteirinho de arquivos (v0.10): serve um .apk do armazenamento
 * pro instalador do sistema, sem expor caminho file:// (o Android
 * moderno proíbe). É o papel do FileProvider do AndroidX, feito à
 * mão porque o app não usa biblioteca externa.
 *
 * Segurança: só serve arquivo DENTRO do armazenamento externo
 * (canonicalizado, sem ".." escapando), só leitura, e o provider
 * nasce fechado (exported=false + grantUriPermissions): quem recebe
 * acesso é só o instalador, pela permissão temporária do intent.
 * Instalar quem confirma é o sistema e o Lucas — nada silencioso.
 */
public class ApkProvider extends ContentProvider {

    public static final String AUTORIDADE =
            "com.lucas.arquivosdaraposa.fileprovider";

    /** Uri content:// pra um arquivo do armazenamento externo. */
    public static Uri uriPara(File arquivo) {
        File raiz = Environment.getExternalStorageDirectory();
        // Canonicalizado dos dois lados (v0.13): o relativo sai do
        // caminho real, não da forma /sdcard que veio no toque.
        String caminho;
        String raizCaminho;
        try {
            caminho = arquivo.getCanonicalPath();
            raizCaminho = raiz.getCanonicalPath();
        } catch (Exception e) {
            caminho = arquivo.getAbsolutePath();
            raizCaminho = raiz.getAbsolutePath();
        }
        String relativo = caminho.startsWith(raizCaminho)
                ? caminho.substring(raizCaminho.length()) : caminho;
        Uri.Builder b = new Uri.Builder()
                .scheme("content").authority(AUTORIDADE);
        for (String parte : relativo.split("/")) {
            if (!parte.isEmpty()) b.appendPath(parte);
        }
        return b.build();
    }

    private File arquivoDaUri(Uri uri) throws FileNotFoundException {
        List<String> partes = uri.getPathSegments();
        File raiz = Environment.getExternalStorageDirectory();
        File alvo = raiz;
        for (String parte : partes) alvo = new File(alvo, parte);
        try {
            String canonico = alvo.getCanonicalPath();
            String raizCanonica = raiz.getCanonicalPath();
            if (!canonico.equals(raizCanonica)
                    && !canonico.startsWith(raizCanonica + File.separator)) {
                throw new FileNotFoundException("fora do armazenamento");
            }
            return new File(canonico);
        } catch (FileNotFoundException e) {
            throw e;
        } catch (Exception e) {
            throw new FileNotFoundException("caminho inválido");
        }
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String modo)
            throws FileNotFoundException {
        if (modo != null && !modo.equals("r")) {
            throw new FileNotFoundException("só leitura");
        }
        File arquivo = arquivoDaUri(uri);
        if (!arquivo.isFile()) throw new FileNotFoundException("não é arquivo");
        return ParcelFileDescriptor.open(
                arquivo, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        try {
            return Visualizador.mimeDoArquivo(arquivoDaUri(uri).getName());
        } catch (Exception e) {
            return "application/vnd.android.package-archive";
        }
    }

    @Override
    public Cursor query(Uri uri, String[] projecao, String selecao,
                        String[] args, String ordem) {
        MatrixCursor cursor = new MatrixCursor(new String[]{
                OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        try {
            File arquivo = arquivoDaUri(uri);
            cursor.addRow(new Object[]{arquivo.getName(), arquivo.length()});
        } catch (Exception ignorado) {
            // Cursor vazio: quem pediu se vira sem nome/tamanho.
        }
        return cursor;
    }

    @Override
    public Uri insert(Uri uri, ContentValues valores) {
        throw new UnsupportedOperationException("só leitura");
    }

    @Override
    public int delete(Uri uri, String selecao, String[] args) {
        throw new UnsupportedOperationException("só leitura");
    }

    @Override
    public int update(Uri uri, ContentValues valores, String selecao,
                      String[] args) {
        throw new UnsupportedOperationException("só leitura");
    }
}

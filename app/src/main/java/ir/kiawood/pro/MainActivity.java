package ir.kiawood.pro;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebSettings;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Toast;
import org.json.JSONObject;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int CREATE_BACKUP = 4101;
    private static final int OPEN_BACKUP = 4102;
    private WebView webView;
    private String pendingExport = null;
    private String pendingExportName = "KiaWood_PRO_Backup.json";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(android.graphics.Color.rgb(22,55,37));
        getWindow().setNavigationBarColor(android.graphics.Color.rgb(22,55,37));
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        webView = new WebView(this);
        webView.setBackgroundColor(android.graphics.Color.WHITE);
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setSupportMultipleWindows(true);
        webView.addJavascriptInterface(new AndroidBridge(), "AndroidBridge");
        webView.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onCreateWindow(WebView view, boolean dialog, boolean userGesture, android.os.Message resultMsg) {
                WebView.HitTestResult hit = view.getHitTestResult();
                String url = hit != null ? hit.getExtra() : null;
                if (url != null) view.loadUrl(url);
                return false;
            }
        });
        webView.setWebViewClient(new WebViewClient());
        setContentView(webView);
        webView.loadUrl("file:///android_asset/index.html");
    }

    private File backupDir() { File d = new File(getFilesDir(), "KiaWood/Backups"); if (!d.exists()) d.mkdirs(); return d; }
    private void saveDaily(String json) throws Exception {
        JSONObject obj = new JSONObject(json);
        if (!obj.has("data") || !(obj.get("data") instanceof JSONObject)) throw new Exception("ساختار پشتیبان معتبر نیست");
        byte[] bytes = obj.toString(2).getBytes("UTF-8");
        File latest = new File(backupDir(), "KiaWood_Latest_Backup.json");
        writeAtomic(latest, bytes);
        String date = new SimpleDateFormat("yyyy-MM-dd", new Locale("fa", "IR")).format(new Date());
        writeAtomic(new File(backupDir(), "KiaWood_AutoBackup_" + date + ".json"), bytes);
        File[] old = backupDir().listFiles((dir, name) -> name.startsWith("KiaWood_AutoBackup_") && name.endsWith(".json"));
        if (old != null && old.length > 30) {
            java.util.Arrays.sort(old, (a,b) -> Long.compare(b.lastModified(), a.lastModified()));
            for (int i=30;i<old.length;i++) old[i].delete();
        }
    }
    private void writeAtomic(File target, byte[] bytes) throws Exception {
        File temp = new File(target.getParentFile(), target.getName()+".tmp");
        try (FileOutputStream out = new FileOutputStream(temp)) { out.write(bytes); out.getFD().sync(); }
        if (target.exists() && !target.delete()) throw new IOException("امکان جایگزینی فایل قبلی نیست");
        if (!temp.renameTo(target)) throw new IOException("ذخیره فایل انجام نشد");
    }
    private void openBackupPicker() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE); i.setType("application/json");
        startActivityForResult(i, OPEN_BACKUP);
    }
    private void createBackupPicker(String json, String name) {
        pendingExport = json; pendingExportName = name;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT); i.addCategory(Intent.CATEGORY_OPENABLE); i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, name); startActivityForResult(i, CREATE_BACKUP);
    }
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            if (requestCode == OPEN_BACKUP) runJs("window.__kwResolveRestore && window.__kwResolveRestore(null)");
            return;
        }
        Uri uri = data.getData();
        try {
            if (requestCode == CREATE_BACKUP) {
                try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) { out.write(pendingExport.getBytes("UTF-8")); out.flush(); }
                pendingExport = null;
                Toast.makeText(this, "فایل پشتیبان ذخیره شد", Toast.LENGTH_LONG).show();
            } else if (requestCode == OPEN_BACKUP) {
                StringBuilder b = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(getContentResolver().openInputStream(uri), "UTF-8"))) { String line; while((line=r.readLine())!=null) b.append(line); }
                JSONObject parsed = new JSONObject(b.toString());
                JSONObject payload = parsed.has("data") ? parsed : new JSONObject().put("data", parsed);
                runJs("window.__kwResolveRestore && window.__kwResolveRestore(" + JSONObject.quote(payload.toString()) + ")");
            }
        } catch (Exception e) {
            Toast.makeText(this, "خطا در فایل پشتیبان: " + e.getMessage(), Toast.LENGTH_LONG).show();
            if (requestCode == OPEN_BACKUP) runJs("window.__kwResolveRestore && window.__kwResolveRestore(null)");
        }
    }
    private void runJs(String js) { if (webView != null) webView.post(() -> webView.evaluateJavascript(js, null)); }

    public class AndroidBridge {
        @JavascriptInterface public boolean saveSnapshot(String json) {
            try { saveDaily(json); return true; } catch(Exception e) { return false; }
        }
        @JavascriptInterface public void exportBackup(String json, String filename) {
            runOnUiThread(() -> createBackupPicker(json, filename));
        }
        @JavascriptInterface public void importBackup() { runOnUiThread(() -> openBackupPicker()); }
        @JavascriptInterface public String appVersion() { return "1.0.0"; }
    }
    @Override public void onBackPressed() {
        runJs("(function(){var b=document.querySelector('[data-kw-nav=back]');if(b){b.click();}else if(typeof activateMainView==='function'){activateMainView('inputPage');}})()");
    }
    @Override protected void onPause() {
        try { if (webView != null) webView.evaluateJavascript("(function(){try{var d={};for(var i=0;i<localStorage.length;i++){var k=localStorage.key(i);d[k]=localStorage.getItem(k)}AndroidBridge.saveSnapshot(JSON.stringify({app:'KiaWood PRO',schemaVersion:1,appVersion:'1.0.0',savedAt:new Date().toISOString(),data:d}));}catch(e){}})()", null); } catch(Exception ignored) {}
        super.onPause();
    }
}

package dev.nextboard.test;
import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import android.webkit.*;
/** The module's page as a root manager shows it, with a root manager that only writes down what it is asked. */
public class Web extends Activity {
    @Override protected void onCreate(Bundle b) {
        setTheme(getIntent().hasExtra("light") ? android.R.style.Theme_DeviceDefault_Light_NoActionBar : android.R.style.Theme_DeviceDefault_NoActionBar);
        super.onCreate(b);
        WebView w = new WebView(this);
        w.getSettings().setJavaScriptEnabled(true);
        w.addJavascriptInterface(new Object() {
            @JavascriptInterface public void exec(String c, String o, String name) {
                Log.i("nbfield", "root: " + c);
                boolean none = getIntent().hasExtra("none");
                String out = c.endsWith(" get") ? none ? "photos=1\\n" : "clips=100\\ngreek=0\\nemoji=Twemoji.ttf\\nphotos=1\\nversion=1.0.7\\nai.10.name=My own\\nai.10.url=https://ai.example.com/v1\\nai.10.model=big one\\nai.10.say=\\nai.10.key=1\\nai.2.name=Groq\\nai.2.url=https://api.groq.com/openai/v1\\nai.2.model=openai/gpt-oss-120b\\nai.2.say=keep my style\\\\nno formal words\\nai.2.key=1\\nai=2\\n" : c.endsWith(" files") ? "font /data/media/0/Download/Vazirmatn[wght].ttf\\nemoji /data/media/0/Download/Telegram/Twemoji.ttf\\n"
                    : c.endsWith(" saved") ? "1798480000 2411724 /data/media/0/Download/NextBoard backup 2026-12-28 18.30.locked\\n1797900000 734003 /data/media/0/Download/NextBoard backup 2026-12-22 01.10.zip\\n" : c.contains(" save") || c.contains(" load ") ? "132 14 x\\n" : c.endsWith(" report") ? "NextBoard report 2026-12-29 17.40.txt\\n" : "";
                int code = c.contains("wrong") ? 3 : 0;
                w.post(() -> w.evaluateJavascript(name + "(" + code + ", '" + out + "', '')", null));
            }
        }, "ksu");
        String l = getIntent().getStringExtra("lang");
        w.loadUrl("file:///android_asset/webroot/index.html" + (l == null ? "" : "?lang=" + l) + (getIntent().hasExtra("page") ? "#" + getIntent().getStringExtra("page") : ""));
        // taps, by a script
        if (getIntent().hasExtra("js")) w.postDelayed(() -> w.evaluateJavascript(getIntent().getStringExtra("js"), x -> Log.i("nbfield", "page: " + x)), 1000);
        w.setFitsSystemWindows(true);
        setContentView(w);
    }
}

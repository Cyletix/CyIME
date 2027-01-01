package com.kingzcheung.xime.service;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import org.json.JSONObject;

/** 一个实时预览 Markdown 的网页编辑器（CodeMirror 6，和 Obsidian 同一个），跑在测试包自己的进程里（LivePreviewSelectionImeTest）。 */
public final class LivePreviewActivity extends Activity {
    private WebView page;
    private Messenger to;
    private final Messenger commands = new Messenger(new Handler(Looper.getMainLooper()) {
        @Override public void handleMessage(Message message) {
            page.evaluateJavascript("place(" + message.arg1 + ")", null);
        }
    });

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        to = getIntent().getParcelableExtra("to");
        page = new WebView(this);
        page.getSettings().setJavaScriptEnabled(true);
        page.addJavascriptInterface(this, "host");
        android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
        frame.setPadding(0, 200, 0, 0);
        frame.addView(page);
        setContentView(frame);
        page.loadDataWithBaseURL("https://example.invalid/",
            "<!doctype html><meta name=viewport content='width=device-width'><style>.b{font-weight:bold}</style><body style='margin:0;font-size:18px'>"
            + "<script>" + script() + "</script><script>start(" + JSONObject.quote(getIntent().getStringExtra("doc")) + ","
            + getIntent().getBooleanExtra("preview", true) + ")</script>", "text/html", "utf-8", null);
    }

    @Override protected void onDestroy() {
        page.destroy();
        super.onDestroy();
    }

    private String script() {
        try (InputStream in = getAssets().open("live_preview/page.js")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] part = new byte[65536];
            for (int read; (read = in.read(part)) > 0; ) out.write(part, 0, read);
            return out.toString("UTF-8").replace("</script", "<\\/script");
        } catch (IOException e) { throw new IllegalStateException(e); }
    }

    @JavascriptInterface public void state(String doc, int anchor, int head, String shown) {
        int[] at = new int[2];
        page.getLocationOnScreen(at);
        Bundle data = new Bundle();
        data.putString("doc", doc);
        data.putString("shown", shown);
        data.putInt("anchor", anchor);
        data.putInt("head", head);
        data.putInt("number", getIntent().getIntExtra("number", -1));
        data.putInt("x", at[0]);
        data.putInt("y", at[1]);
        data.putParcelable("commands", commands);
        Message message = Message.obtain();
        message.setData(data);
        try { to.send(message); } catch (RemoteException ignored) { }
    }
}

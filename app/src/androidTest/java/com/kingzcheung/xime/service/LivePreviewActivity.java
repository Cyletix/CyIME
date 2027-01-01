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
            String text = message.getData().getString("doc");
            page.evaluateJavascript((text == null ? "" : "load(" + JSONObject.quote(text) + ");") + "place(" + message.arg1 + ")", null);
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
            + (getIntent().hasExtra("plain") ? plain(getIntent().getStringExtra("plain"))
            : "<script>" + script() + "</script><script>start(" + JSONObject.quote(getIntent().getStringExtra("doc")) + ","
            + getIntent().getBooleanExtra("preview", true) + ");window.load=function(d){view.dispatch({changes:{from:0,to:view.state.doc.length,insert:d}})}</script>"), "text/html", "utf-8", null);
    }

    @Override protected void onDestroy() {
        page.destroy();
        super.onDestroy();
    }

    /** 不带编辑器的网页：textarea，或直接能写字的一段（contenteditable，邮箱、公众号、笔记应用里常见）。 */
    private String plain(String kind) {
        boolean area = kind.equals("textarea");
        return (area ? "<textarea id=e style='width:96%;height:200px;font-size:18px'></textarea>"
            : "<div id=e contenteditable style='min-height:200px;outline:none'></div>")
            + "<script>var e=document.getElementById('e'),area=" + area + ";"
            + "function count(n,o){var r=document.createRange();r.setStart(e,0);r.setEnd(n,o);return r.toString().length}"
            + "function load(d){if(area)e.value=d;else e.textContent=d.replace(/  /g,' \\u00a0')}"
            + "function place(at){e.focus();if(area){e.setSelectionRange(at,at);return}"
            + "var w=document.createTreeWalker(e,4),n,left=at;while(n=w.nextNode()){if(left<=n.length){getSelection().collapse(n,left);return}left-=n.length}"
            + "getSelection().collapse(e,0)}"
            + "load(" + JSONObject.quote(getIntent().getStringExtra("doc")) + ");"
            + "setInterval(function(){var s=getSelection(),text=area?e.value:e.innerText,a=area?e.selectionStart:0,h=area?e.selectionEnd:0;"
            + "if(!area&&s.anchorNode&&e.contains(s.anchorNode)){a=count(s.anchorNode,s.anchorOffset);h=count(s.focusNode,s.focusOffset)}"
            + "host.state(text,a,h,text)},60)</script>";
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

package com.kingzcheung.xime.service;

import android.app.Activity;
import android.os.Bundle;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

/**
 * 一个网页输入框和一个「发送」按钮，跑在测试包自己的进程里（EnglishReplaceHostImeTest）。
 * 用 Java、只用系统类：这个进程里没有应用的 Kotlin 库。每 100 毫秒把框里的字报回去。
 */
public final class WebFieldActivity extends Activity {
    private WebView page;
    private Messenger to;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        to = getIntent().getParcelableExtra("to");
        boolean leaves = getIntent().getBooleanExtra("leaves", false);
        page = new WebView(this);
        page.getSettings().setJavaScriptEnabled(true);
        page.addJavascriptInterface(this, "host");
        page.setPadding(0, 0, 0, 0);
        android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
        frame.setPadding(0, 200, 0, 0);
        frame.addView(page);
        setContentView(frame);
        page.loadDataWithBaseURL("https://example.invalid/",
            "<!doctype html><meta name=viewport content='width=device-width'><body style='margin:0'>"
            + "<textarea id=t style='position:absolute;left:0;top:0;width:300px;height:100px;font-size:20px'></textarea>"
            + "<button id=b style='position:absolute;left:0;top:120px;width:200px;height:60px'>send</button>"
            + "<script>var seen=0,t=document.getElementById('t'),b=document.getElementById('b');"
            + "document.addEventListener('selectionchange',function(){if(document.activeElement===t&&t.selectionStart!==t.selectionEnd){seen++;"
            + (leaves ? "t.blur();" : "") + "}});"
            + "b.addEventListener('mousedown',function(e){e.preventDefault()});"
            + "b.addEventListener('click',function(){t.value='';seen=0;t.focus()});"
            + "setInterval(function(){host.report(t.value,seen)},100);</script>", "text/html", "utf-8", null);
    }

    @JavascriptInterface public void report(String value, int seen) {
        int[] at = new int[2];
        page.getLocationOnScreen(at);
        Bundle data = new Bundle();
        data.putString("value", value);
        data.putInt("seen", seen);
        data.putInt("number", getIntent().getIntExtra("number", -1));
        data.putInt("x", at[0]);
        data.putInt("y", at[1]);
        Message message = Message.obtain();
        message.setData(data);
        try { to.send(message); } catch (RemoteException ignored) { }
    }
}

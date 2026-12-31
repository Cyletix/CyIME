package com.kingzcheung.xime.service;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.view.autofill.AutofillManager;

/** 假的密码管理器的解锁页：一秒半以后算解锁，把账号交回去。 */
public final class FillUnlockActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().getDecorView().setBackgroundColor(0xFFB0D0FF);
        new Handler(getMainLooper()).postDelayed(() -> {
            setResult(RESULT_OK, new Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, FakeFillService.accounts(this)));
            finish();
        }, 1500);
    }
}

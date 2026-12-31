package com.kingzcheung.xime.service;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;

/** 登录页：账号、密码两个框，各 200 像素高，从 200 像素处开始。跑在测试包自己的进程里，只用系统类（InlineAutofillImeTest）。 */
public final class FillFieldActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FakeFillService.locked = getIntent().getBooleanExtra("locked", false);
        FakeFillService.unlockSlice = getIntent().getParcelableExtra("unlock");
        FakeFillService.accountSlices = getIntent().getParcelableArrayListExtra("accounts");
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(0, 200, 0, 0);
        page.setBackgroundColor(0xFFFFFFFF);
        page.addView(field(View.AUTOFILL_HINT_USERNAME, 1), new LinearLayout.LayoutParams(-1, 200));
        page.addView(field(View.AUTOFILL_HINT_PASSWORD, 129), new LinearLayout.LayoutParams(-1, 200));
        page.setFocusableInTouchMode(true);
        setContentView(page);
        page.requestFocus();
    }

    private EditText field(String hint, int type) {
        EditText box = new EditText(this);
        box.setInputType(type);
        box.setAutofillHints(hint);
        box.setHint(hint);
        return box;
    }
}

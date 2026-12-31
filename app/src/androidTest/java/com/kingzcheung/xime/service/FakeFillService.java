package com.kingzcheung.xime.service;

import android.app.PendingIntent;
import android.app.assist.AssistStructure;
import android.app.slice.Slice;
import android.content.Context;
import android.content.Intent;
import android.os.CancellationSignal;
import android.service.autofill.AutofillService;
import android.service.autofill.Dataset;
import android.service.autofill.FillCallback;
import android.service.autofill.FillRequest;
import android.service.autofill.FillResponse;
import android.service.autofill.InlinePresentation;
import android.service.autofill.SaveCallback;
import android.service.autofill.SaveRequest;
import android.util.Log;
import android.view.autofill.AutofillId;
import android.view.autofill.AutofillValue;
import android.view.inputmethod.InlineSuggestionsRequest;
import android.widget.RemoteViews;
import android.widget.inline.InlinePresentationSpec;
import java.util.ArrayList;
import java.util.List;

/** 假的密码管理器：给登录页两个虚构账号；锁着时先给一条「解锁」，点了开 {@link FillUnlockActivity}。和 Bitwarden 一样走系统的内嵌建议。 */
public final class FakeFillService extends AutofillService {
    static boolean locked;
    static Slice unlockSlice;
    static ArrayList<Slice> accountSlices;
    private static List<AutofillId> ids = new ArrayList<>();
    private static InlinePresentationSpec spec;

    @Override public void onFillRequest(FillRequest request, CancellationSignal cancel, FillCallback callback) {
        List<AutofillId> found = new ArrayList<>();
        AssistStructure page = request.getFillContexts().get(request.getFillContexts().size() - 1).getStructure();
        for (int i = 0; i < page.getWindowNodeCount(); i++) collect(page.getWindowNodeAt(i).getRootViewNode(), found);
        InlineSuggestionsRequest inline = request.getInlineSuggestionsRequest();
        Log.i("InlineAutofillImeTest", "RESULT fill request fields=" + found.size() + " inline=" + (inline != null) + " locked=" + locked);
        if (found.size() < 2 || inline == null || accountSlices == null) { callback.onSuccess(null); return; }
        ids = found;
        spec = inline.getInlinePresentationSpecs().get(0);
        if (!locked) { callback.onSuccess(accounts(this)); return; }
        PendingIntent unlock = PendingIntent.getActivity(this, 7, new Intent(this, FillUnlockActivity.class),
            PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_CANCEL_CURRENT);
        callback.onSuccess(new FillResponse.Builder()
            .setAuthentication(ids.toArray(new AutofillId[0]), unlock.getIntentSender(), row(this, "unlock"), new InlinePresentation(unlockSlice, spec, false))
            .build());
    }

    static FillResponse accounts(Context context) {
        FillResponse.Builder response = new FillResponse.Builder();
        for (int i = 0; i < accountSlices.size(); i++) {
            Dataset.Builder account = new Dataset.Builder(row(context, "user" + i));
            account.setInlinePresentation(new InlinePresentation(accountSlices.get(i), spec, false));
            for (AutofillId id : ids) account.setValue(id, AutofillValue.forText("user" + i));
            response.addDataset(account.build());
        }
        return response.build();
    }

    private static RemoteViews row(Context context, String text) {
        RemoteViews views = new RemoteViews(context.getPackageName(), android.R.layout.simple_list_item_1);
        views.setTextViewText(android.R.id.text1, text);
        return views;
    }

    private static void collect(AssistStructure.ViewNode node, List<AutofillId> into) {
        if (node.getAutofillHints() != null && node.getAutofillHints().length > 0) into.add(node.getAutofillId());
        for (int i = 0; i < node.getChildCount(); i++) collect(node.getChildAt(i), into);
    }

    @Override public void onSaveRequest(SaveRequest request, SaveCallback callback) { callback.onSuccess(); }
}

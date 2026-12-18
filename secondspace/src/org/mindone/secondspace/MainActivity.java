/*
 * Copyright (C) 2026 MindOne CN Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.mindone.secondspace;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.fingerprint.Fingerprint;
import android.hardware.fingerprint.FingerprintEnrollOptions;
import android.hardware.fingerprint.FingerprintManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SecondSpaceManager;
import android.os.UserHandle;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.InputType;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.android.internal.widget.LockPatternUtils;
import com.android.internal.widget.LockscreenCredential;
import com.android.internal.widget.VerifyCredentialResponse;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final String TAG = "MindOneSecondSpace";
    private static final int REQ_PICK_FILE_TO_OTHER = 1001;

    private final ExecutorService mBg = Executors.newSingleThreadExecutor();
    private final Handler mUi = new Handler(Looper.getMainLooper());
    private LockPatternUtils mLpu;
    private FingerprintManager mFpm;
    private LinearLayout mRoot;
    private CancellationSignal mActiveEnrollCancel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mLpu = new LockPatternUtils(this);
        mFpm = getSystemService(FingerprintManager.class);
        if (getActionBar() != null) {
            getActionBar().setTitle(R.string.app_name);
            getActionBar().setDisplayHomeAsUpEnabled(true);
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        mRoot = new LinearLayout(this);
        mRoot.setOrientation(LinearLayout.VERTICAL);
        int p = dp(16);
        mRoot.setPadding(p, p, p, dp(32));
        scroll.addView(mRoot, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshUi();
    }

    @Override
    protected void onPause() {
        super.onPause();
        cancelActiveEnroll();
    }

    @Override
    public boolean onNavigateUp() {
        finish();
        return true;
    }

    private void cancelActiveEnroll() {
        if (mActiveEnrollCancel != null && !mActiveEnrollCancel.isCanceled()) {
            mActiveEnrollCancel.cancel();
        }
        mActiveEnrollCancel = null;
    }

    private void refreshUi() {
        mRoot.removeAllViews();
        final boolean exists = SecondSpaceManager.hasSecondSpace();
        final boolean inSecond = SecondSpaceManager.isInSecondSpace();
        final int myUserId = UserHandle.myUserId();

        if (!exists) {
            buildNotCreatedUi();
        } else {
            buildDashboardUi(inSecond, myUserId);
        }
    }

    // ==================== Not Created UI ====================

    private void buildNotCreatedUi() {
        LinearLayout card = makeCard();
        addTitle(card, getString(R.string.intro_title));
        addBody(card, getString(R.string.intro_body));

        Button btnCreate = makePrimaryButton(getString(R.string.btn_create_space));
        btnCreate.setOnClickListener(v -> startCreateWizard());
        card.addView(btnCreate);
        mRoot.addView(card);
    }

    private void startCreateWizard() {
        if (!mLpu.isSecure(UserHandle.USER_SYSTEM)) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.need_main_lock_title)
                    .setMessage(R.string.need_main_lock_msg)
                    .setPositiveButton(R.string.action_go_settings, (d, w) ->
                            startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS)))
                    .setNegativeButton(R.string.action_cancel, null)
                    .show();
            return;
        }
        promptVerifyCredential(UserHandle.USER_SYSTEM,
                getString(R.string.verify_main_title),
                getString(R.string.verify_main_msg),
                (mainCred, gkHandle) -> promptSetSecondSpacePin(mainCred));
    }

    private void promptSetSecondSpacePin(LockscreenCredential mainCred) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), dp(4));

        EditText et1 = new EditText(this);
        et1.setHint(R.string.hint_second_pin);
        et1.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        box.addView(et1);

        EditText et2 = new EditText(this);
        et2.setHint(R.string.hint_second_pin_confirm);
        et2.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        box.addView(et2);

        new AlertDialog.Builder(this)
                .setTitle(R.string.set_second_pin_title)
                .setView(box)
                .setPositiveButton(R.string.btn_create_confirm, (d, w) -> {
                    String p1 = et1.getText().toString().trim();
                    String p2 = et2.getText().toString().trim();
                    if (p1.length() < 4 || p1.length() > 16) {
                        toast(getString(R.string.err_pin_length));
                        return;
                    }
                    if (!p1.equals(p2)) {
                        toast(getString(R.string.err_pin_mismatch));
                        return;
                    }
                    createSpaceAsync(mainCred, p1);
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void createSpaceAsync(LockscreenCredential mainCred, String secondPin) {
        AlertDialog progress = showWorkingDialog(getString(R.string.working_creating));
        mBg.execute(() -> {
            try {
                LockscreenCredential candidate = LockscreenCredential.createPin(secondPin);
                VerifyCredentialResponse sameCheck = mLpu.verifyCredential(
                        candidate, UserHandle.USER_SYSTEM, 0);
                if (sameCheck != null && sameCheck.isMatched()) {
                    mUi.post(() -> {
                        progress.dismiss();
                        toast(getString(R.string.err_pin_same_as_main));
                    });
                    return;
                }

                int secondId = SecondSpaceManager.createSecondSpace("Second space");
                if (secondId == UserHandle.USER_NULL) {
                    mUi.post(() -> {
                        progress.dismiss();
                        toast(getString(R.string.err_create_failed));
                    });
                    return;
                }

                boolean setOk = mLpu.setLockCredential(
                        LockscreenCredential.createPin(secondPin),
                        LockscreenCredential.createNone(),
                        secondId);
                if (!setOk) {
                    Log.e(TAG, "setLockCredential failed for user " + secondId);
                }

                mLpu.verifyCredential(LockscreenCredential.createPin(secondPin), secondId, 0);

                mUi.post(() -> {
                    progress.dismiss();
                    refreshUi();
                    new AlertDialog.Builder(this)
                            .setTitle(R.string.created_title)
                            .setMessage(R.string.created_msg)
                            .setPositiveButton(R.string.btn_enter_now, (dd, ww) ->
                                    SecondSpaceManager.switchSpaceSilent(secondId))
                            .setNegativeButton(R.string.btn_later, null)
                            .show();
                });
            } catch (Exception e) {
                Log.e(TAG, "createSpaceAsync error", e);
                mUi.post(() -> {
                    progress.dismiss();
                    toast(getString(R.string.err_create_exception, e.getMessage()));
                });
            }
        });
    }

    // ==================== Dashboard UI ====================

    private void buildDashboardUi(boolean inSecond, int myUserId) {
        final int secondId = SecondSpaceManager.getSecondSpaceUserId();
        final int otherUserId = inSecond ? UserHandle.USER_SYSTEM : secondId;

        LinearLayout statusCard = makeCard();
        addTitle(statusCard, getString(inSecond ? R.string.status_in_second : R.string.status_in_main));
        int mainTrigCount = SecondSpaceManager.getTriggerFingerIds(UserHandle.USER_SYSTEM).length;
        int secTrigCount = SecondSpaceManager.getTriggerFingerIds(secondId).length;
        addBody(statusCard, getString(R.string.status_body, secondId, mainTrigCount, secTrigCount));

        Button btnSwitch = makePrimaryButton(getString(
                inSecond ? R.string.btn_switch_to_main : R.string.btn_switch_to_second));
        btnSwitch.setOnClickListener(v -> SecondSpaceManager.switchSpaceSilent(otherUserId));
        statusCard.addView(btnSwitch);
        mRoot.addView(statusCard);

        LinearLayout fpCard = makeCard();
        addTitle(fpCard, getString(R.string.fp_card_title));
        addBody(fpCard, getString(R.string.fp_card_body));

        Button btnBindToSecond = makeSecondaryButton(getString(R.string.btn_bind_to_second));
        btnBindToSecond.setOnClickListener(v -> startTriggerFingerEnroll(
                UserHandle.USER_SYSTEM, secondId, getString(R.string.title_bind_to_second)));
        fpCard.addView(btnBindToSecond);

        Button btnBindToMain = makeSecondaryButton(getString(R.string.btn_bind_to_main));
        btnBindToMain.setOnClickListener(v -> startTriggerFingerEnroll(
                secondId, UserHandle.USER_SYSTEM, getString(R.string.title_bind_to_main)));
        fpCard.addView(btnBindToMain);

        if (inSecond) {
            Button btnSecondNativeFp = makeSecondaryButton(getString(R.string.btn_second_native_fp));
            btnSecondNativeFp.setOnClickListener(v ->
                    startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS)));
            fpCard.addView(btnSecondNativeFp);
        }

        if (mainTrigCount > 0 || secTrigCount > 0) {
            Button btnClearFp = makeSecondaryButton(getString(R.string.btn_clear_trigger_fp));
            btnClearFp.setOnClickListener(v -> confirmClearTriggerFingers(secondId));
            fpCard.addView(btnClearFp);
        }
        mRoot.addView(fpCard);

        LinearLayout privacyCard = makeCard();
        addTitle(privacyCard, getString(R.string.privacy_card_title));

        LinearLayout hideRow = new LinearLayout(this);
        hideRow.setOrientation(LinearLayout.HORIZONTAL);
        hideRow.setGravity(Gravity.CENTER_VERTICAL);
        hideRow.setPadding(0, dp(4), 0, dp(8));

        LinearLayout hideText = new LinearLayout(this);
        hideText.setOrientation(LinearLayout.VERTICAL);
        TextView hideTitle = new TextView(this);
        hideTitle.setText(R.string.hide_entry_title);
        hideTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        hideTitle.setTypeface(null, Typeface.BOLD);
        TextView hideDesc = new TextView(this);
        hideDesc.setText(R.string.hide_entry_desc);
        hideDesc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hideDesc.setAlpha(0.75f);
        hideText.addView(hideTitle);
        hideText.addView(hideDesc);
        hideRow.addView(hideText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Switch swHide = new Switch(this);
        swHide.setChecked(SecondSpaceManager.isHideMainEntryEnabled());
        swHide.setOnCheckedChangeListener((btn, checked) -> {
            SecondSpaceManager.setHideMainEntryEnabled(checked);
            toast(getString(checked ? R.string.toast_entry_hidden : R.string.toast_entry_shown));
        });
        hideRow.addView(swHide);
        privacyCard.addView(hideRow);

        TextView lockLabel = new TextView(this);
        lockLabel.setText(R.string.autolock_label);
        lockLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        lockLabel.setTypeface(null, Typeface.BOLD);
        lockLabel.setPadding(0, dp(8), 0, dp(4));
        privacyCard.addView(lockLabel);

        RadioGroup rg = new RadioGroup(this);
        int curMode = SecondSpaceManager.getAutoLockMode();
        int[] labelRes = new int[] {
                R.string.autolock_never,
                R.string.autolock_5min,
                R.string.autolock_immediate
        };
        for (int i = 0; i < labelRes.length; i++) {
            RadioButton rb = new RadioButton(this);
            rb.setId(100 + i);
            rb.setText(labelRes[i]);
            rb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            rb.setChecked(curMode == i);
            rg.addView(rb);
        }
        rg.setOnCheckedChangeListener((group, checkedId) -> {
            int mode = checkedId - 100;
            SecondSpaceManager.setAutoLockMode(mode);
            toast(getString(R.string.toast_autolock_updated));
        });
        privacyCard.addView(rg);

        Button btnLockNow = makeSecondaryButton(getString(R.string.btn_lock_now));
        btnLockNow.setOnClickListener(v -> {
            AlertDialog p = showWorkingDialog(getString(R.string.working_locking));
            mBg.execute(() -> {
                boolean ok = SecondSpaceManager.lockSecondSpaceNow();
                mUi.post(() -> {
                    p.dismiss();
                    toast(getString(ok ? R.string.toast_locked_ok : R.string.toast_locked_fail));
                });
            });
        });
        privacyCard.addView(btnLockNow);
        mRoot.addView(privacyCard);

        LinearLayout migrateCard = makeCard();
        addTitle(migrateCard, getString(R.string.migrate_card_title));
        addBody(migrateCard, getString(R.string.migrate_card_body));

        Button btnCloneApps = makeSecondaryButton(getString(R.string.btn_clone_apps));
        btnCloneApps.setOnClickListener(v -> showCloneAppsDialog(secondId));
        migrateCard.addView(btnCloneApps);

        Button btnCopyFile = makeSecondaryButton(getString(
                inSecond ? R.string.btn_export_file : R.string.btn_import_file));
        btnCopyFile.setOnClickListener(v -> {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            pick.setType("*/*");
            startActivityForResult(pick, REQ_PICK_FILE_TO_OTHER);
        });
        migrateCard.addView(btnCopyFile);
        mRoot.addView(migrateCard);

        LinearLayout dangerCard = makeCard();
        addTitle(dangerCard, getString(R.string.delete_card_title));
        addBody(dangerCard, getString(R.string.delete_card_body));
        Button btnDelete = makeDangerButton(getString(R.string.btn_delete_space));
        btnDelete.setOnClickListener(v -> confirmDeleteSecondSpace(myUserId));
        dangerCard.addView(btnDelete);
        mRoot.addView(dangerCard);
    }

    // ==================== Dual-Pool Fingerprint Enrollment ====================

    private void startTriggerFingerEnroll(int ownerUserId, int targetSpaceUserId, String title) {
        if (mFpm == null || !mFpm.isHardwareDetected()) {
            toast(getString(R.string.err_no_fp_hw));
            return;
        }
        String who = getString(ownerUserId == UserHandle.USER_SYSTEM
                ? R.string.who_main : R.string.who_second);
        promptVerifyCredential(ownerUserId, title,
                getString(R.string.verify_fp_enroll_msg, who),
                (cred, gkHandle) -> runFingerprintEnrollFlow(ownerUserId, targetSpaceUserId, gkHandle, title));
    }

    private void runFingerprintEnrollFlow(int ownerUserId, int targetSpaceUserId,
            long gkHandle, String title) {
        mFpm.generateChallenge(ownerUserId, (sensorId, userId, challenge) -> mBg.execute(() -> {
            VerifyCredentialResponse hatResp = mLpu.verifyGatekeeperPasswordHandle(
                    gkHandle, challenge, ownerUserId);
            byte[] hat = hatResp != null ? hatResp.getGatekeeperHAT() : null;
            if (hat == null) {
                mUi.post(() -> toast(getString(R.string.err_hat_failed)));
                return;
            }
            Set<Integer> beforeIds = new HashSet<>();
            List<Fingerprint> beforeList = mFpm.getEnrolledFingerprints(ownerUserId);
            if (beforeList != null) {
                for (Fingerprint f : beforeList) beforeIds.add(f.getBiometricId());
            }

            mUi.post(() -> showEnrollProgressDialog(
                    ownerUserId, targetSpaceUserId, hat, beforeIds, title));
        }));
    }

    private void showEnrollProgressDialog(int ownerUserId, int targetSpaceUserId,
            byte[] hat, Set<Integer> beforeIds, String title) {
        cancelActiveEnroll();
        mActiveEnrollCancel = new CancellationSignal();

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), dp(16), dp(24), dp(12));

        TextView tvMsg = new TextView(this);
        tvMsg.setText(R.string.fp_enroll_prompt);
        tvMsg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        box.addView(tvMsg);

        ProgressBar pb = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        pb.setProgress(0);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pbLp.topMargin = dp(12);
        box.addView(pb, pbLp);

        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(box)
                .setCancelable(false)
                .setNegativeButton(R.string.action_cancel, (d, w) -> cancelActiveEnroll())
                .show();

        final int[] initialRemaining = new int[] { -1 };
        FingerprintEnrollOptions opts = new FingerprintEnrollOptions.Builder().build();

        mFpm.enroll(hat, mActiveEnrollCancel, ownerUserId,
                new FingerprintManager.EnrollmentCallback() {
                    @Override
                    public void onEnrollmentError(int errMsgId, CharSequence errString) {
                        mUi.post(() -> {
                            if (dlg.isShowing()) dlg.dismiss();
                            toast(getString(R.string.fp_enroll_aborted, errString));
                        });
                    }

                    @Override
                    public void onEnrollmentHelp(int helpMsgId, CharSequence helpString) {
                        mUi.post(() -> tvMsg.setText(helpString));
                    }

                    @Override
                    public void onEnrollmentProgress(int remaining) {
                        mUi.post(() -> {
                            if (initialRemaining[0] < 0) {
                                initialRemaining[0] = Math.max(remaining + 1, 1);
                            }
                            int pct = (int) (100L * (initialRemaining[0] - remaining) / initialRemaining[0]);
                            pb.setProgress(Math.min(100, Math.max(5, pct)));
                            tvMsg.setText(remaining > 0
                                    ? getString(R.string.fp_enroll_remaining, remaining)
                                    : getString(R.string.fp_enroll_finishing));
                        });
                        if (remaining == 0) {
                            mBg.execute(() -> {
                                int newFingerId = 0;
                                List<Fingerprint> afterList = mFpm.getEnrolledFingerprints(ownerUserId);
                                if (afterList != null) {
                                    for (Fingerprint f : afterList) {
                                        if (!beforeIds.contains(f.getBiometricId())) {
                                            newFingerId = f.getBiometricId();
                                            break;
                                        }
                                    }
                                }
                                if (newFingerId != 0) {
                                    SecondSpaceManager.registerTriggerFinger(
                                            ownerUserId, newFingerId, targetSpaceUserId);
                                }
                                final int registered = newFingerId;
                                mUi.post(() -> {
                                    if (dlg.isShowing()) dlg.dismiss();
                                    toast(getString(registered != 0
                                            ? R.string.fp_enroll_success
                                            : R.string.fp_enroll_no_id));
                                    refreshUi();
                                });
                            });
                        }
                    }
                },
                FingerprintManager.ENROLL_ENROLL,
                opts);
    }

    private void confirmClearTriggerFingers(int secondId) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.clear_fp_title)
                .setMessage(R.string.clear_fp_msg)
                .setPositiveButton(R.string.btn_confirm_clear, (d, w) -> mBg.execute(() -> {
                    clearTriggerFingersForUser(UserHandle.USER_SYSTEM);
                    clearTriggerFingersForUser(secondId);
                    mUi.post(() -> {
                        toast(getString(R.string.toast_cleared_fp));
                        refreshUi();
                    });
                }))
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void clearTriggerFingersForUser(int userId) {
        int[] ids = SecondSpaceManager.getTriggerFingerIds(userId);
        List<Fingerprint> enrolled = mFpm != null ? mFpm.getEnrolledFingerprints(userId) : null;
        for (int fid : ids) {
            SecondSpaceManager.unregisterTriggerFinger(userId, fid);
            if (enrolled != null) {
                for (Fingerprint f : enrolled) {
                    if (f.getBiometricId() == fid) {
                        mFpm.remove(f, userId, new FingerprintManager.RemovalCallback() {});
                    }
                }
            }
        }
    }

    // ==================== App Cloning & File Migration ====================

    private void showCloneAppsDialog(int secondId) {
        AlertDialog loading = showWorkingDialog(getString(R.string.working_loading_apps));
        mBg.execute(() -> {
            PackageManager pm = getPackageManager();
            List<ApplicationInfo> mainApps = pm.getInstalledApplicationsAsUser(0, UserHandle.USER_SYSTEM);
            List<ApplicationInfo> secApps = pm.getInstalledApplicationsAsUser(0, secondId);
            Set<String> secPkgs = new HashSet<>();
            for (ApplicationInfo ai : secApps) secPkgs.add(ai.packageName);

            List<ApplicationInfo> candidates = new ArrayList<>();
            for (ApplicationInfo ai : mainApps) {
                boolean isSystem = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                if (!isSystem && !secPkgs.contains(ai.packageName)) {
                    candidates.add(ai);
                }
            }
            Collections.sort(candidates, (a, b) ->
                    pm.getApplicationLabel(a).toString()
                            .compareToIgnoreCase(pm.getApplicationLabel(b).toString()));

            mUi.post(() -> {
                loading.dismiss();
                if (candidates.isEmpty()) {
                    toast(getString(R.string.toast_no_clone_apps));
                    return;
                }
                CharSequence[] names = new CharSequence[candidates.size()];
                boolean[] checked = new boolean[candidates.size()];
                for (int i = 0; i < candidates.size(); i++) {
                    names[i] = pm.getApplicationLabel(candidates.get(i))
                            + " (" + candidates.get(i).packageName + ")";
                }
                new AlertDialog.Builder(this)
                        .setTitle(R.string.clone_dialog_title)
                        .setMultiChoiceItems(names, checked, (d, which, isChecked) -> checked[which] = isChecked)
                        .setPositiveButton(R.string.btn_clone_selected, (d, w) -> {
                            List<String> toClone = new ArrayList<>();
                            for (int i = 0; i < checked.length; i++) {
                                if (checked[i]) toClone.add(candidates.get(i).packageName);
                            }
                            if (toClone.isEmpty()) return;
                            AlertDialog p = showWorkingDialog(getString(R.string.working_cloning));
                            mBg.execute(() -> {
                                int okCount = 0;
                                for (String pkg : toClone) {
                                    if (SecondSpaceManager.installExistingPackageInSecondSpace(pkg)) {
                                        okCount++;
                                    }
                                }
                                final int done = okCount;
                                mUi.post(() -> {
                                    p.dismiss();
                                    toast(getString(R.string.toast_cloned_count, done, toClone.size()));
                                });
                            });
                        })
                        .setNegativeButton(R.string.action_cancel, null)
                        .show();
            });
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_FILE_TO_OTHER && resultCode == RESULT_OK && data != null) {
            Uri srcUri = data.getData();
            if (srcUri != null) {
                copyUriToOtherSpace(srcUri);
            }
        }
    }

    private void copyUriToOtherSpace(Uri srcUri) {
        final boolean inSecond = SecondSpaceManager.isInSecondSpace();
        final int targetUserId = inSecond
                ? UserHandle.USER_SYSTEM
                : SecondSpaceManager.getSecondSpaceUserId();
        AlertDialog p = showWorkingDialog(getString(R.string.working_copying));
        mBg.execute(() -> {
            try {
                String displayName = queryDisplayName(srcUri);
                String mime = getContentResolver().getType(srcUri);
                if (mime == null) mime = "application/octet-stream";

                Context targetCtx = createContextAsUser(UserHandle.of(targetUserId), 0);
                ContentResolver dstCr = targetCtx.getContentResolver();
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Downloads.DISPLAY_NAME, displayName);
                cv.put(MediaStore.Downloads.MIME_TYPE, mime);
                cv.put(MediaStore.Downloads.RELATIVE_PATH,
                        Environment.DIRECTORY_DOWNLOADS + "/SecondSpaceTransfer");
                Uri dstUri = dstCr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (dstUri == null) throw new IllegalStateException("MediaStore insert returned null");

                try (InputStream in = getContentResolver().openInputStream(srcUri);
                     OutputStream out = dstCr.openOutputStream(dstUri)) {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        out.write(buf, 0, n);
                    }
                }
                mUi.post(() -> {
                    p.dismiss();
                    toast(getString(R.string.toast_copied_file, displayName));
                });
            } catch (Exception e) {
                Log.e(TAG, "copyUriToOtherSpace failed", e);
                mUi.post(() -> {
                    p.dismiss();
                    toast(getString(R.string.toast_copy_failed, e.getMessage()));
                });
            }
        });
    }

    private String queryDisplayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    String name = c.getString(idx);
                    if (name != null && !name.isEmpty()) return name;
                }
            }
        } catch (Exception ignored) {}
        return "transferred_" + System.currentTimeMillis();
    }

    // ==================== Delete Second Space ====================

    private void confirmDeleteSecondSpace(int myUserId) {
        promptVerifyCredential(myUserId,
                getString(R.string.verify_delete_title),
                getString(R.string.verify_delete_msg),
                (cred, gkHandle) -> new AlertDialog.Builder(this)
                        .setTitle(R.string.delete_final_title)
                        .setMessage(R.string.delete_final_msg)
                        .setPositiveButton(R.string.btn_delete_forever, (d, w) -> {
                            AlertDialog p = showWorkingDialog(getString(R.string.working_deleting));
                            mBg.execute(() -> {
                                boolean ok = SecondSpaceManager.deleteSecondSpace();
                                mUi.post(() -> {
                                    p.dismiss();
                                    toast(getString(ok ? R.string.toast_deleted_ok : R.string.toast_deleted_fail));
                                    refreshUi();
                                });
                            });
                        })
                        .setNegativeButton(R.string.action_cancel, null)
                        .show());
    }

    // ==================== Credential Prompt Helper ====================

    private interface CredentialCallback {
        void onVerified(LockscreenCredential credential, long gkHandle);
    }

    private void promptVerifyCredential(int userId, String title, String msg, CredentialCallback cb) {
        int credType = mLpu.getCredentialTypeForUser(userId);
        if (credType == LockPatternUtils.CREDENTIAL_TYPE_PATTERN) {
            toast(getString(R.string.err_pattern_not_supported));
            return;
        }
        EditText et = new EditText(this);
        et.setHint(credType == LockPatternUtils.CREDENTIAL_TYPE_PIN
                ? R.string.hint_enter_pin : R.string.hint_enter_password);
        if (credType == LockPatternUtils.CREDENTIAL_TYPE_PIN) {
            et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        } else {
            et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        }
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(et, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(msg)
                .setView(box)
                .setPositiveButton(R.string.action_verify, (d, w) -> {
                    String raw = et.getText().toString();
                    if (raw.isEmpty()) return;
                    mBg.execute(() -> {
                        LockscreenCredential cred = (credType == LockPatternUtils.CREDENTIAL_TYPE_PIN)
                                ? LockscreenCredential.createPin(raw)
                                : LockscreenCredential.createPassword(raw);
                        VerifyCredentialResponse resp = mLpu.verifyCredential(
                                cred, userId, LockPatternUtils.VERIFY_FLAG_REQUEST_GK_PW_HANDLE);
                        if (resp != null && resp.isMatched()) {
                            long handle = resp.getGatekeeperPasswordHandle();
                            mUi.post(() -> cb.onVerified(cred, handle));
                        } else {
                            mUi.post(() -> toast(getString(R.string.err_wrong_credential)));
                        }
                    });
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    // ==================== UI Helpers ====================

    private LinearLayout makeCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        int p = dp(16);
        card.setPadding(p, p, p, p);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x14808080);
        bg.setCornerRadius(dp(16));
        card.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(14);
        card.setLayoutParams(lp);
        return card;
    }

    private void addTitle(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(0, 0, 0, dp(6));
        parent.addView(tv);
    }

    private void addBody(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setAlpha(0.82f);
        tv.setPadding(0, 0, 0, dp(10));
        parent.addView(tv);
    }

    private Button makePrimaryButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1A73E8);
        bg.setCornerRadius(dp(12));
        b.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        b.setLayoutParams(lp);
        return b;
    }

    private Button makeSecondaryButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        b.setLayoutParams(lp);
        return b;
    }

    private Button makeDangerButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFFD93025);
        bg.setCornerRadius(dp(12));
        b.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        b.setLayoutParams(lp);
        return b;
    }

    private AlertDialog showWorkingDialog(String msg) {
        return new AlertDialog.Builder(this)
                .setMessage(msg)
                .setCancelable(false)
                .show();
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }
}

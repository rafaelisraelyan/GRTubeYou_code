package com.liskovsoft.smartyoutubetv2.common.app.presenters.settings;

import android.content.Context;

import androidx.appcompat.app.AlertDialog;

import com.liskovsoft.sharedutils.helpers.MessageHelpers;
import com.liskovsoft.smartyoutubetv2.common.R;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.base.BasePresenter;
import com.liskovsoft.smartyoutubetv2.common.utils.BugReport;
import com.liskovsoft.smartyoutubetv2.common.utils.BugReportSender;
import com.liskovsoft.smartyoutubetv2.common.utils.SimpleEditDialog;

/** Preview the exact snapshot before sending. Device diagnostics are opt-in per report. */
public class BugReportPresenter extends BasePresenter<Void> {
    public BugReportPresenter(Context context) {
        super(context);
    }

    public static BugReportPresenter instance(Context context) {
        return new BugReportPresenter(context);
    }

    public void show() {
        if (!BugReportSender.isConfigured()) {
            MessageHelpers.showMessage(getContext(), R.string.bug_report_no_receiver);
            return;
        }

        SimpleEditDialog.showMultiline(
                getContext(),
                getContext().getString(R.string.bug_report),
                getContext().getString(R.string.bug_report_hint),
                "",
                text -> {
                    preview(text, false);
                    return true;
                },
                null);
    }

    private void preview(String description, boolean diagnostics) {
        try {
            BugReport report = BugReport.collect(getContext(), description, diagnostics);
            String message = report.getDescription() + "\n\n" + report.getHead() + "\n" + report.getLog();
            AlertDialog.Builder builder = new AlertDialog.Builder(getContext(), R.style.AppDialog)
                    .setTitle(R.string.bug_report_preview)
                    .setMessage(message)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setNeutralButton(diagnostics ? R.string.bug_report_remove_details : R.string.bug_report_add_details,
                            (dialog, which) -> preview(description, !diagnostics));
            if (diagnostics || !report.getDescription().isEmpty()) {
                builder.setPositiveButton(R.string.bug_report_send, (dialog, which) -> send(report));
            }
            builder.show();
        } catch (RuntimeException error) {
            MessageHelpers.showMessage(getContext(),
                    getContext().getString(R.string.bug_report_failed, String.valueOf(error.getMessage())));
        }
    }

    private void send(BugReport report) {
        MessageHelpers.showMessage(getContext(), R.string.bug_report_sending);
        BugReportSender.sendAsync(report, new BugReportSender.Callback() {
            @Override
            public void onSent(int lines, boolean truncated) {
                MessageHelpers.showMessage(getContext(), truncated
                        ? R.string.bug_report_sent_truncated
                        : R.string.bug_report_sent);
            }

            @Override
            public void onFailed(String reason) {
                // Rule 10: the failure is stated. A silent failure here means the user
                // walks away believing a report was filed.
                MessageHelpers.showMessage(getContext(),
                        getContext().getString(R.string.bug_report_failed, reason));
            }
        });
    }
}
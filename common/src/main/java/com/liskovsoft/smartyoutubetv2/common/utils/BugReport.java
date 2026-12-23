package com.liskovsoft.smartyoutubetv2.common.utils;

import android.content.Context;
import android.os.Build;

import com.liskovsoft.sharedutils.helpers.AppInfoHelpers;
import com.liskovsoft.sharedutils.helpers.Helpers;

import java.util.ArrayList;
import java.util.List;

/** Only explicitly listed diagnostics may be attached. Never read application logs. */
public final class BugReport {
    private final String mDescription;
    private final String mHead;
    private final String mLog;
    private final boolean mTruncated;
    private final int mTotalLines;

    private BugReport(String description, String head, String log, boolean truncated, int totalLines) {
        mDescription = description == null ? "" : description;
        mHead = head;
        mLog = log;
        mTruncated = truncated;
        mTotalLines = totalLines;
    }

    /** What the user wrote, verbatim, or empty when they wrote nothing. */
    public String getDescription() {
        return mDescription;
    }

    public String getHead() {
        return mHead;
    }

    public String getLog() {
        return mLog;
    }

    /** @return true when lines were dropped, so the report can say so rather than lie. */
    public boolean isTruncated() {
        return mTruncated;
    }

    public int getTotalLines() {
        return mTotalLines;
    }

    public static BugReport collect(Context context, String description) {
        return collect(context, description, false);
    }

    public static BugReport collect(Context context, String description, boolean diagnostics) {
        String clean = description == null ? "" : description.trim();
        if (!diagnostics) {
            String version = context == null ? "?" : AppInfoHelpers.getAppVersionName(context);
            return new BugReport(clean, "GRTubeYou", "version: " + version, false, 1);
        }

        List<String> lines = deviceLines(context);
        lines.addAll(appLines(context));
        return new BugReport(clean, head(context), join(lines), false, lines.size());
    }

    private static List<String> deviceLines(Context context) {
        List<String> lines = new ArrayList<>();

        lines.add("");
        lines.add("----- device -----");

        if (context != null) {
            lines.add("app version: " + AppInfoHelpers.getAppVersionName(context));
            lines.add("app code:    " + AppInfoHelpers.getAppVersionCode(context));
        }

        lines.add("device:      " + Helpers.getDeviceName());
        lines.add("android:     " + Helpers.getAndroidVersion() + " (SDK " + Build.VERSION.SDK_INT + ")");
        lines.add("build:       " + Build.DISPLAY);
        lines.add("abi:         " + JoinAbis());
        lines.add("dpi:         " + Helpers.getDeviceDpi(context));
        lines.add("reported at: " + Helpers.getCurrentTime());

        if (context != null) {
            Runtime runtime = Runtime.getRuntime();
            long totalMb = runtime.totalMemory() / (1024 * 1024);
            long freeMb = runtime.freeMemory() / (1024 * 1024);
            lines.add("heap:        " + freeMb + " MB free of " + totalMb + " MB");
        }

        return lines;
    }

    /** What the app can say about itself that is relevant to a crash. */
    private static List<String> appLines(Context context) {
        List<String> lines = new ArrayList<>();

        lines.add("");
        lines.add("----- app -----");

        if (context != null) {
            lines.add("package:     " + context.getPackageName());
        }

        lines.add("screen:      " + screenSize(context));

        return lines;
    }

    private static String JoinAbis() {
        try {
            String[] abis = Build.SUPPORTED_ABIS;
            if (abis == null || abis.length == 0) {
                return "(none reported)";
            }

            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < abis.length; i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                sb.append(abis[i]);
            }

            return sb.toString();
        } catch (Throwable t) {
            return "(unavailable)";
        }
    }

    private static String screenSize(Context context) {
        if (context == null) {
            return "(unknown)";
        }

        try {
            android.util.DisplayMetrics metrics = context.getResources().getDisplayMetrics();
            return metrics.widthPixels + "x" + metrics.heightPixels + " px, density "
                    + metrics.density;
        } catch (Throwable t) {
            return "(unavailable)";
        }
    }

    /** The short block shown at the top of the report, where a reader looks first. */
    private static String head(Context context) {
        StringBuilder sb = new StringBuilder();
        sb.append("version:     ").append(context == null ? "?" : AppInfoHelpers.getAppVersionName(context))
                .append(" (").append(context == null ? "?" : AppInfoHelpers.getAppVersionCode(context)).append(')');
        sb.append("\ndevice:      ").append(Helpers.getDeviceName());
        sb.append("\nandroid:     ").append(Helpers.getAndroidVersion());
        return sb.toString();
    }

    private static String join(List<String> lines) {
        StringBuilder sb = new StringBuilder();

        for (String line : lines) {
            sb.append(line == null ? "" : line).append('\n');
        }

        return sb.toString();
    }
}

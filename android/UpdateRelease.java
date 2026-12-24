package id.tamanbermain.app;

/** Validasi metadata release GitHub, tanpa bergantung pada Android. */
final class UpdateRelease {
    static final String TAG_PREFIX = "android-v1.0.";
    static final String APK_NAME = "Taman_Bermain.apk";
    static final String RELEASE_BASE = "https://github.com/rakaoemardi/taman_bemain/releases/download/";
    final int code;
    final String version;
    final String downloadUrl;

    private UpdateRelease(int code, String version, String downloadUrl) {
        this.code = code; this.version = version; this.downloadUrl = downloadUrl;
    }

    static UpdateRelease parse(int installedCode, String tag, boolean draft, boolean prerelease,
                               String name, String url, long size) {
        if (draft || prerelease || tag == null || !tag.startsWith(TAG_PREFIX)
                || !APK_NAME.equals(name) || size <= 0) return null;
        String suffix = tag.substring(TAG_PREFIX.length());
        if (!suffix.matches("[1-9][0-9]{0,9}")) return null;
        long n;
        try { n = Long.parseLong(suffix); } catch (NumberFormatException e) { return null; }
        if (n > 2100000000L - 100L) return null;
        int code = (int) n + 100;
        String expectedUrl = RELEASE_BASE + tag + "/" + APK_NAME;
        if (code <= installedCode || !expectedUrl.equals(url)) return null;
        return new UpdateRelease(code, "1.0." + suffix, url);
    }
}

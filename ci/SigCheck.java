import android.content.Context; import android.content.pm.*; import java.security.MessageDigest;
/** asks Android for the signature inside an APK file in the ways REPLAY could ask; installs nothing */
public class SigCheck {
  static String hex(Signature[] s) throws Exception { if (s == null || s.length == 0) return "nothing"; byte[] d = MessageDigest.getInstance("SHA-256").digest(s[0].toByteArray()); StringBuilder b = new StringBuilder(); for (byte x : d) b.append(String.format("%02x", x)); return b.toString(); }
  public static void main(String[] a) throws Exception {
    android.os.Looper.prepareMainLooper(); Class<?> t = Class.forName("android.app.ActivityThread"); Object at = t.getMethod("systemMain").invoke(null);
    PackageManager pm = ((Context) t.getMethod("getSystemContext").invoke(at)).getPackageManager(); int C = PackageManager.GET_SIGNING_CERTIFICATES, S = PackageManager.GET_SIGNATURES;
    System.out.println("Android " + android.os.Build.VERSION.RELEASE + " (API " + android.os.Build.VERSION.SDK_INT + ")");
    for (int f : new int[]{C, S, C | S}) { PackageInfo i = pm.getPackageArchiveInfo(a[0], f); String n = f == C ? "certificates only (1.4 to 2.0)" : f == S ? "signatures only" : "both together (the fix)";
      if (i == null) { System.out.println(n + ": can't read the file"); continue; }
      System.out.println(n + ": signingInfo=" + (i.signingInfo == null ? "nothing" : hex(i.signingInfo.getSigningCertificateHistory())) + " signatures=" + hex(i.signatures) + " " + i.packageName + " " + i.versionName); }
    System.exit(0); } }

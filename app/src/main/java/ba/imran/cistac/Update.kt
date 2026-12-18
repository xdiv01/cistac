package ba.imran.cistac

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Ažuriranje iz zadnjeg GitHub releasea (javni repo, bez tokena) → Androidov prozor za instalaciju. Preuzeto iz Rasporeda. */
object Update {
    private const val API = "https://api.github.com/repos/xdiv01/cistac/releases/latest"
    const val ASSET = "cistac.apk"

    class Release(val version: String, val url: String)

    fun mine(c: Context) = c.packageManager.getPackageInfo(c.packageName, 0).versionName.orEmpty()

    /** Novija verzija na GitHubu ili null ako je ova najnovija. Baca grešku ako provjera ne uspije. */
    suspend fun check(c: Context): Release? = withContext(Dispatchers.IO) {
        val release = JSONObject(open(API, "application/vnd.github+json").inputStream.bufferedReader().readText())
        val latest = release.getString("tag_name").removePrefix("v")
        if (!newer(latest, mine(c))) return@withContext null
        val assets = release.getJSONArray("assets")
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.getString("name") == ASSET }
            ?: error("release $latest nema $ASSET")
        Release(latest, apk.getString("browser_download_url"))
    }

    /** "1.10" > "1.9": poredi brojeve, ne tekst. */
    fun newer(a: String, b: String): Boolean {
        val x = a.split(".").map { it.toIntOrNull() ?: 0 }
        val y = b.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }

    /** Preuzme APK u sesiju PackageInstallera; sistem onda pita korisnika (vidi [Installed]). */
    suspend fun install(c: Context, r: Release) = withContext(Dispatchers.IO) {
        val conn = open(r.url, "application/octet-stream")
        val pi = c.packageManager.packageInstaller
        val id = pi.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL))
        pi.openSession(id).use { s ->
            conn.inputStream.use { input -> s.openWrite(ASSET, 0, -1).use { input.copyTo(it); s.fsync(it) } }
            val done = PendingIntent.getBroadcast(c, 1, Intent(c, Installed::class.java), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            s.commit(done.intentSender)
        }
    }

    private fun open(url: String, accept: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000; readTimeout = 30_000
        setRequestProperty("Accept", accept)
        if (responseCode >= 400) error("GitHub $responseCode")
    }

    /** Sistem traži potvrdu korisnika: pokaži njegov prozor. */
    class Installed : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            if (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1) != PackageInstaller.STATUS_PENDING_USER_ACTION) return
            intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)?.let { c.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }
}

package dev.tvremote.phone.picker

import android.content.Intent
import android.content.res.Configuration
import android.view.View
import dev.tvremote.core.T
import dev.tvremote.core.Words
import dev.tvremote.i18n.Langs
import dev.tvremote.phone.MainActivity
import dev.tvremote.phone.R
import dev.tvremote.phone.ui.Popup
import dev.tvremote.phone.ui.col
import dev.tvremote.phone.ui.dp
import dev.tvremote.phone.ui.row

/** Only a fresh launcher entry; shares, installer callbacks, and activity restoration own their original flow. */
internal fun MainActivity.connectOnLaunch(launch: Intent?) {
    val fromLauncher = launch != null && launch.action == Intent.ACTION_MAIN && launch.hasCategory(Intent.CATEGORY_LAUNCHER)
    if (!fromLauncher || host != null) return
    startupTv(pref(STARTUP_TV), savedIps(), fromLauncher)?.let(::connectSaved)
}

internal fun MainActivity.startupTvRow(): View {
    val localized = createConfigurationContext(Configuration(resources.configuration).apply { setLocale(Langs.locale(Words.lang)) })
    val label = localized.getString(R.string.fork_startup_tv_title)
    val deviceList = localized.getString(R.string.fork_startup_tv_device_list)
    return row(label) { chooseStartupTv(label, deviceList) }
}

private fun MainActivity.chooseStartupTv(label: String, deviceList: String) {
    val options = col().apply { setPadding(dp(16), dp(4), dp(16), dp(4)) }
    val dialog = Popup.Builder(this).setTitle(label)
        .setView(options).setNegativeButton(T("common.cancel"), null).create()
    val saved = savedIps()
    val selected = startupTv(pref(STARTUP_TV), saved, launcher = true)
    fun option(ip: String?, name: String) {
        options.addView(row(name + if (ip == selected) "   ✓" else "") {
            if (ip == null) prefs.edit().remove(STARTUP_TV).apply()
            else if (ip in savedIps()) prefs.edit().putString(STARTUP_TV, ip).apply()
            dialog.dismiss()
        })
    }
    option(null, deviceList)
    saved.forEach { ip -> option(ip, title(ip).let { if (it == ip) ip else "$it · $ip" }) }
    dialog.show()
}

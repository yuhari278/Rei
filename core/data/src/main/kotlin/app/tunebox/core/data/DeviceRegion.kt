package app.tunebox.core.data

import android.content.Context
import android.telephony.TelephonyManager
import java.util.Locale

/**
 * The country the phone is in, for "Automatic" region: the mobile network's or SIM's
 * country first (the language setting is often "English (US)" anywhere in the world),
 * then the locale's, then US.
 */
fun deviceCountry(context: Context): String {
    val telephony = context.getSystemService(TelephonyManager::class.java)
    return listOfNotNull(
        telephony?.networkCountryIso,
        telephony?.simCountryIso,
        Locale.getDefault().country,
    ).map { it.uppercase() }.firstOrNull { it.length == 2 } ?: "US"
}

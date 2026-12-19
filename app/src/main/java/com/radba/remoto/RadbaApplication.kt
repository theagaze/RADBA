package com.radba.remoto

import android.app.Application
import com.radba.remoto.util.AppStrings
import org.conscrypt.Conscrypt
import java.security.Security

class RadbaApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppStrings.init(this)
        runCatching {
            if (Security.getProvider("Conscrypt") == null) {
                Security.insertProviderAt(Conscrypt.newProvider(), 1)
            }
        }
    }
}

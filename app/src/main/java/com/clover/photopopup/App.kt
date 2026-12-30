package com.clover.photopopup

import android.app.Activity
import android.app.Application
import android.os.Bundle

/** 앱 전체에서 화면이 보이는지 지켜보다가, 하나도 안 보이면 비밀 갤러리를 바로 잠근다. */
class App : Application() {

    override fun onCreate() {
        super.onCreate()
        Ui.dark = Prefs.dark(this)
        registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {
                Vault.onStart()
            }

            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {
                Vault.onStop(activity.isChangingConfigurations)
            }

            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }
}

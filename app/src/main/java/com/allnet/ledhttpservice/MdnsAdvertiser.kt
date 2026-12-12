package com.allnet.ledhttpservice

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log

/**
 * Handles mDNS network discovery via Android NsdManager.
 */
object MdnsAdvertiser {
    private const val TAG = "MdnsAdvertiser"
    private const val SERVICE_TYPE = "_allnet-led._tcp."

    private var nsdManager: NsdManager? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var isRegistered = false

    @Synchronized
    fun register(context: Context, port: Int, deviceName: String) {
        unregister(context)

        val manager = context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
        nsdManager = manager

        val serviceInfo = NsdServiceInfo().apply {
            serviceType = SERVICE_TYPE
            serviceName = deviceName
            setPort(port)
            setAttribute("id", SettingsManager.getInstallationUuid())
            setAttribute("name", deviceName)
            setAttribute("appVersion", "3.0")
        }

        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                Log.d(TAG, "mDNS service registered: ${serviceInfo.serviceName}")
                isRegistered = true
            }

            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.e(TAG, "mDNS registration failed: errorCode=$errorCode")
                isRegistered = false
            }

            override fun onServiceUnregistered(arg0: NsdServiceInfo) {
                Log.d(TAG, "mDNS service unregistered")
                isRegistered = false
            }

            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                Log.e(TAG, "mDNS unregistration failed: errorCode=$errorCode")
            }
        }

        registrationListener = listener
        try {
            manager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: Exception) {
            Log.e(TAG, "Exception registering mDNS service: ${e.message}")
        }
    }

    @Synchronized
    fun unregister(context: Context) {
        val listener = registrationListener
        val manager = nsdManager
        if (listener != null && manager != null && isRegistered) {
            try {
                manager.unregisterService(listener)
            } catch (e: Exception) {
                Log.e(TAG, "Exception unregistering mDNS service: ${e.message}")
            }
        }
        registrationListener = null
        isRegistered = false
    }

    @Synchronized
    fun isRegistered(): Boolean = isRegistered
}

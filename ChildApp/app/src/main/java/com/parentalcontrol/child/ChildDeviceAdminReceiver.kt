package com.parentalcontrol.child

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast

class ChildDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        Toast.makeText(context, "Home Safety: protection activated", Toast.LENGTH_SHORT).show()
    }

    /**
     * Legacy Device Admin can only display this warning. It cannot enforce a
     * parent password or prevent deactivation. Real uninstall blocking is
     * available only when the app has been provisioned as Device Owner.
     */
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        return "Basic Device Admin can be deactivated here. Parent-controlled uninstall blocking requires Device Owner provisioning."
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        // Record that basic Device Admin was deactivated. Legacy Device Admin
        // cannot prevent this OS-level action; Device Owner is required for that.
        val store = ConfigStore(context)
        store.pairedWithParentId = store.pairedWithParentId + "|ADMIN_DISABLED_AT_${System.currentTimeMillis()}"
    }
}

package com.edosko.wp

object SessionHolder {
    var email: String = ""
    var androidId: String = ""
    var recoveryState: com.edosko.wp.model.RecoveryState? = null
    var recoveryInProgress: Boolean = false
}

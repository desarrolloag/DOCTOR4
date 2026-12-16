package com.agelectronica.doctor4assistant.robot

import android.util.Log
import com.agelectronica.doctor4assistant.domain.model.RobotEmotion
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StubRobotController @Inject constructor() : RobotHardwareController {
    override fun onEmotionChanged(emotion: RobotEmotion) {
        Log.d("Doctor4Stub", "Estado visual/corporal -> $emotion")
    }

    override fun nodGreeting() {
        Log.d("Doctor4Stub", "Saludo físico diferido para v2 (SDK del chasis)")
    }

    override fun stopAllMotion() {
        Log.d("Doctor4Stub", "Stop de movimiento (stub)")
    }
}

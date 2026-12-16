package com.agelectronica.doctor4assistant.robot

import com.agelectronica.doctor4assistant.domain.model.RobotEmotion

/**
 * Capa de abstracción para el SDK físico de DOCTOR4-ROBOT.
 * En v1 se inyecta [StubRobotController]; cuando se integre el .aar del chasis,
 * implementa esta interfaz para controlar las 24 articulaciones, LiDAR y cámara facial.
 */
interface RobotHardwareController {
    fun onEmotionChanged(emotion: RobotEmotion)
    fun nodGreeting()
    fun stopAllMotion()
}

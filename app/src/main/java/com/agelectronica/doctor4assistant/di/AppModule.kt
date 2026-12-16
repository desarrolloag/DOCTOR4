package com.agelectronica.doctor4assistant.di

import com.agelectronica.doctor4assistant.robot.RobotHardwareController
import com.agelectronica.doctor4assistant.robot.StubRobotController
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AppModule {

    @Binds
    @Singleton
    abstract fun bindRobotHardwareController(
        impl: StubRobotController
    ): RobotHardwareController
}

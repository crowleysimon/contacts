package com.crowleysimon.contacts.di

import com.crowleysimon.contacts.data.ContactsRepository
import com.crowleysimon.contacts.data.SystemContactsRepository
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
    abstract fun bindContactsRepository(implementation: SystemContactsRepository): ContactsRepository
}

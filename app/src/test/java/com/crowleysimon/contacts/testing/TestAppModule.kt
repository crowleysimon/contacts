package com.crowleysimon.contacts.testing

import com.crowleysimon.contacts.data.ContactsRepository
import com.crowleysimon.contacts.di.AppModule
import com.crowleysimon.contacts.ui.FakeContactsRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import javax.inject.Singleton

@Module
@TestInstallIn(
    components = [SingletonComponent::class],
    replaces = [AppModule::class],
)
object TestAppModule {
    @Provides
    @Singleton
    fun provideFakeRepository(): FakeContactsRepository = FakeContactsRepository()

    @Provides
    @Singleton
    fun bindContactsRepository(fake: FakeContactsRepository): ContactsRepository = fake
}

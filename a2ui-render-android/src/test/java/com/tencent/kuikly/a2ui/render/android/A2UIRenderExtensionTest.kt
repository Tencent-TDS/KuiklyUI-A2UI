package com.tencent.kuikly.a2ui.render.android

import android.app.Application
import android.content.Context
import com.tencent.kuikly.a2ui.dsl.A2UICustomViewRegistry
import com.tencent.kuikly.core.render.android.IKuiklyRenderExport
import com.tencent.kuikly.core.render.android.KuiklyRenderView
import com.tencent.kuikly.core.render.android.expand.component.KRView
import com.tencent.kuikly.core.render.android.exception.KuiklyRenderModuleExportException
import com.tencent.kuikly.core.render.android.exception.KuiklyRenderViewExportException
import com.tencent.kuikly.core.render.android.scheduler.KuiklyRenderCoreContextScheduler
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = ExtensionTestApplication::class)
class A2UIRenderExtensionTest {
    private val application: ExtensionTestApplication
        get() = RuntimeEnvironment.getApplication() as ExtensionTestApplication

    @Before
    fun setUp() {
        A2UIAndroidNativeMethodHandler.uninstall()
        A2UIAndroidCustomViewRegistry.unregister(CUSTOM_VIEW)
        onContext { A2UICustomViewRegistry.unregister(CUSTOM_VIEW) }
    }

    @After
    fun tearDown() {
        application.failRegister = false
        application.failUnregister = false
        A2UIAndroidNativeMethodHandler.uninstall()
        A2UIAndroidCustomViewRegistry.unregister(CUSTOM_VIEW)
        onContext { A2UICustomViewRegistry.unregister(CUSTOM_VIEW) }
    }

    @Test
    fun explicitRegistrationCreatesA2UIViewsAndFreshModulesWithoutInstall() {
        val export = newExport()
        assertA2UIFactoriesMissing(export)
        A2UIRenderRegistration.register(export)
        assertTrue(export.createRenderView(A2UINestedScrollHostView.VIEW_NAME, application) is A2UINestedScrollHostView)
        assertTrue(export.createRenderView(A2UIScrollRenderView.VIEW_NAME, application) is A2UIScrollRenderView)
        assertTrue(export.createModule(A2UIBridgeModule.MODULE_NAME) is A2UIBridgeModule)
        assertNotSame(export.createModule(A2UIBridgeModule.MODULE_NAME), export.createModule(A2UIBridgeModule.MODULE_NAME))
        assertEquals(0, application.callbackRegistrations)
    }

    @Test
    fun registrationOnlyAffectsTheSuppliedPageExport() {
        val first = newExport()
        val second = newExport()
        A2UIRenderRegistration.register(first)
        assertTrue(first.createModule(A2UIBridgeModule.MODULE_NAME) is A2UIBridgeModule)
        assertA2UIFactoriesMissing(second)
        A2UIRenderRegistration.register(second)
        assertTrue(second.createRenderView(A2UINestedScrollHostView.VIEW_NAME, application) is A2UINestedScrollHostView)
        assertNotSame(first.createModule(A2UIBridgeModule.MODULE_NAME), second.createModule(A2UIBridgeModule.MODULE_NAME))
    }

    @Test
    fun registrationPreservesDistinctHostViewAndModuleFactories() {
        val export = newExport()
        val localView = KRView(application)
        val localModule = A2UIBridgeModule()
        export.renderViewExport("KRListView", { localView })
        export.renderViewExport("KRScrollView", { localView })
        export.renderViewExport(HOST_VIEW, { localView })
        export.moduleExport(HOST_MODULE) { localModule }
        A2UIAndroidCustomViewRegistry.register(CUSTOM_VIEW, { CustomView(it) })
        A2UIRenderRegistration.register(export)
        assertSame(localView, export.createRenderView("KRListView", application))
        assertSame(localView, export.createRenderView("KRScrollView", application))
        assertSame(localView, export.createRenderView(HOST_VIEW, application))
        assertSame(localModule, export.createModule(HOST_MODULE))
        assertTrue(export.createRenderView(CUSTOM_VIEW, application) is CustomView)
        assertTrue(export.createModule(A2UIBridgeModule.MODULE_NAME) is A2UIBridgeModule)
    }

    @Test
    fun customNamesRequireRegistrationInEachHostExport() {
        val first = newExport()
        val second = newExport()
        A2UIRenderRegistration.register(first)
        A2UIAndroidCustomViewRegistry.register(CUSTOM_VIEW, { CustomView(it) })
        assertThrows(KuiklyRenderViewExportException::class.java) { first.createRenderView(CUSTOM_VIEW, application) }
        A2UIRenderRegistration.register(first)
        val firstView = first.createRenderView(CUSTOM_VIEW, application)
        assertTrue(firstView is CustomView)
        assertSame(application, (firstView as CustomView).context)
        assertThrows(KuiklyRenderViewExportException::class.java) { second.createRenderView(CUSTOM_VIEW, application) }
        A2UIRenderRegistration.register(second)
        val secondView = second.createRenderView(CUSTOM_VIEW, application)
        assertTrue(secondView is CustomView)
        assertNotSame(firstView, secondView)
    }

    @Test
    fun unregisterDisablesRegisteredImplementationWithoutDestroyingExistingView() {
        val export = newExport()
        A2UIAndroidCustomViewRegistry.register(CUSTOM_VIEW, { CustomView(it) })
        A2UIRenderRegistration.register(export)
        val existing = export.createRenderView(CUSTOM_VIEW, application) as CustomView
        A2UIAndroidCustomViewRegistry.unregister(CUSTOM_VIEW)
        assertFalse(A2UIAndroidCustomViewRegistry.isRegistered(CUSTOM_VIEW))
        assertNull(A2UIAndroidCustomViewRegistry.get(CUSTOM_VIEW))
        assertEquals(KRView::class.java, export.createRenderView(CUSTOM_VIEW, application).javaClass)
        assertFalse(existing.destroyed)
    }

    @Test
    fun reservedNamesCannotReplaceSdkFactories() {
        A2UIAndroidCustomViewRegistry.register(A2UINestedScrollHostView.VIEW_NAME, { CustomView(it) })
        A2UIAndroidCustomViewRegistry.register(A2UIScrollRenderView.VIEW_NAME, { CustomView(it) })
        assertFalse(A2UIAndroidCustomViewRegistry.isRegistered(A2UINestedScrollHostView.VIEW_NAME))
        assertFalse(A2UIAndroidCustomViewRegistry.isRegistered(A2UIScrollRenderView.VIEW_NAME))
    }

    @Test
    fun applicationInstallIsIdempotentAndIndependentOfExportRegistration() {
        val registered = newExport()
        A2UIRenderRegistration.register(registered)
        A2UIAndroidCustomViewRegistry.register(CUSTOM_VIEW, { CustomView(it) })
        A2UIAndroidNativeMethodHandler.install(application)
        A2UIAndroidNativeMethodHandler.install(application)
        assertEquals(1, application.callbackRegistrations)
        onContext { assertTrue(A2UICustomViewRegistry.isRegistered(CUSTOM_VIEW)) }
        assertA2UIFactoriesMissing(newExport())
        assertThrows(KuiklyRenderViewExportException::class.java) { registered.createRenderView(CUSTOM_VIEW, application) }
        A2UIAndroidNativeMethodHandler.uninstall()
        A2UIAndroidNativeMethodHandler.uninstall()
        assertEquals(1, application.callbackUnregistrations)
        assertTrue(registered.createModule(A2UIBridgeModule.MODULE_NAME) is A2UIBridgeModule)
        assertTrue(registered.createRenderView(A2UINestedScrollHostView.VIEW_NAME, application) is A2UINestedScrollHostView)
        A2UIAndroidNativeMethodHandler.install(application)
        assertEquals(2, application.callbackRegistrations)
        assertA2UIFactoriesMissing(newExport())
    }

    @Test
    fun reinstallReconcilesAnUnregisterCancelledWithThePreviousGeneration() {
        A2UIAndroidNativeMethodHandler.install(application)
        A2UIAndroidCustomViewRegistry.register(CUSTOM_VIEW, { CustomView(it) })
        onContext { assertTrue(A2UICustomViewRegistry.isRegistered(CUSTOM_VIEW)) }
        val blocked = CountDownLatch(1)
        val release = CountDownLatch(1)
        KuiklyRenderCoreContextScheduler.scheduleTask {
            blocked.countDown()
            release.await(10, TimeUnit.SECONDS)
        }
        try {
            assertTrue(blocked.await(10, TimeUnit.SECONDS))
            A2UIAndroidCustomViewRegistry.unregister(CUSTOM_VIEW)
            A2UIAndroidNativeMethodHandler.uninstall()
            A2UIAndroidNativeMethodHandler.install(application)
        } finally {
            release.countDown()
        }
        onContext { assertFalse(A2UICustomViewRegistry.isRegistered(CUSTOM_VIEW)) }
    }

    @Test
    fun callbackCleanupFailureStillRemovesRegistryListenersAndAllowsReinstall() {
        val export = newExport()
        A2UIRenderRegistration.register(export)
        A2UIAndroidNativeMethodHandler.install(application)
        application.failUnregister = true
        val failure = assertThrows(IllegalStateException::class.java) { A2UIAndroidNativeMethodHandler.uninstall() }
        assertEquals("unregister failed", failure.message)
        assertEquals(1, application.callbackUnregistrations)
        A2UIAndroidCustomViewRegistry.register(CUSTOM_VIEW, { CustomView(it) })
        onContext { assertFalse(A2UICustomViewRegistry.isRegistered(CUSTOM_VIEW)) }
        A2UIAndroidNativeMethodHandler.uninstall()
        assertEquals(1, application.callbackUnregistrations)
        assertTrue(export.createModule(A2UIBridgeModule.MODULE_NAME) is A2UIBridgeModule)
        application.failUnregister = false
        A2UIAndroidNativeMethodHandler.install(application)
        assertEquals(2, application.callbackRegistrations)
        onContext { assertTrue(A2UICustomViewRegistry.isRegistered(CUSTOM_VIEW)) }
        assertA2UIFactoriesMissing(newExport())
    }

    @Test
    fun failedInstallationPreservesItsErrorAndCleansUpIndependentInstallState() {
        val export = newExport()
        A2UIRenderRegistration.register(export)
        application.failRegister = true
        application.failUnregister = true
        val failure = assertThrows(IllegalStateException::class.java) {
            A2UIAndroidNativeMethodHandler.install(application)
        }
        assertEquals("register failed", failure.message)
        assertEquals("unregister failed", failure.suppressed.single().message)
        assertEquals(1, application.callbackRegistrations)
        assertEquals(1, application.callbackUnregistrations)
        A2UIAndroidNativeMethodHandler.uninstall()
        assertEquals(1, application.callbackUnregistrations)
        assertTrue(export.createModule(A2UIBridgeModule.MODULE_NAME) is A2UIBridgeModule)
        assertA2UIFactoriesMissing(newExport())
        A2UIAndroidCustomViewRegistry.register(CUSTOM_VIEW, { CustomView(it) })
        onContext { assertFalse(A2UICustomViewRegistry.isRegistered(CUSTOM_VIEW)) }
        application.failRegister = false
        application.failUnregister = false
        A2UIAndroidNativeMethodHandler.install(application)
        assertEquals(2, application.callbackRegistrations)
        onContext { assertTrue(A2UICustomViewRegistry.isRegistered(CUSTOM_VIEW)) }
        assertA2UIFactoriesMissing(newExport())
    }

    @Test
    fun registrationDoesNotHideDistinctHostFactoryErrors() {
        val export = newExport()
        val failure = IllegalStateException("host factory failed")
        export.renderViewExport(HOST_VIEW, { throw failure })
        export.moduleExport(HOST_MODULE) { throw failure }
        A2UIRenderRegistration.register(export)
        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            export.createRenderView(HOST_VIEW, application)
        })
        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            export.createModule(HOST_MODULE)
        })
    }

    private fun newExport(): IKuiklyRenderExport =
        KuiklyRenderView(application, enablePreloadClass = false).kuiklyRenderExport

    private fun assertA2UIFactoriesMissing(export: IKuiklyRenderExport) {
        assertThrows(KuiklyRenderViewExportException::class.java) {
            export.createRenderView(A2UINestedScrollHostView.VIEW_NAME, application)
        }
        assertThrows(KuiklyRenderViewExportException::class.java) {
            export.createRenderView(A2UIScrollRenderView.VIEW_NAME, application)
        }
        assertThrows(KuiklyRenderModuleExportException::class.java) {
            export.createModule(A2UIBridgeModule.MODULE_NAME)
        }
    }

    private fun onContext(task: () -> Unit) {
        val done = CountDownLatch(1)
        val failure = AtomicReference<Throwable>()
        KuiklyRenderCoreContextScheduler.scheduleTask {
            try {
                task()
            } catch (error: Throwable) {
                failure.set(error)
            } finally {
                done.countDown()
            }
        }
        assertTrue("Context Thread did not finish", done.await(10, TimeUnit.SECONDS))
        failure.get()?.let { throw it }
    }

    private class CustomView(context: Context) : KRView(context) {
        var destroyed = false
        override fun onDestroy() {
            destroyed = true
            super.onDestroy()
        }
    }

    companion object {
        private const val CUSTOM_VIEW = "A2UIExtensionTestView"
        private const val HOST_VIEW = "RegistrationTestHostView"
        private const val HOST_MODULE = "RegistrationTestHostModule"
    }
}

class ExtensionTestApplication : Application() {
    var callbackRegistrations = 0
    var callbackUnregistrations = 0
    var failRegister = false
    var failUnregister = false

    override fun registerActivityLifecycleCallbacks(callback: ActivityLifecycleCallbacks) {
        callbackRegistrations++
        check(!failRegister) { "register failed" }
        super.registerActivityLifecycleCallbacks(callback)
    }

    override fun unregisterActivityLifecycleCallbacks(callback: ActivityLifecycleCallbacks) {
        callbackUnregistrations++
        super.unregisterActivityLifecycleCallbacks(callback)
        check(!failUnregister) { "unregister failed" }
    }
}

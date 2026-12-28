package com.tencent.kuikly.a2ui.render.android

import android.app.Application
import android.content.Context
import com.tencent.kuikly.core.render.android.KuiklyRenderExtensionRegistry
import com.tencent.kuikly.core.render.android.KuiklyRenderView
import com.tencent.kuikly.core.render.android.expand.component.KRView
import com.tencent.kuikly.core.render.android.exception.KuiklyRenderViewExportException
import com.tencent.kuikly.a2ui.dsl.A2UICustomViewRegistry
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
        KuiklyRenderExtensionRegistry.register(A2UIRenderExtension)
    }

    @After
    fun tearDown() {
        A2UIAndroidNativeMethodHandler.uninstall()
        KuiklyRenderExtensionRegistry.unregister(A2UIRenderExtension)
        A2UIAndroidCustomViewRegistry.unregister(CUSTOM_VIEW)
    }

    @Test
    fun standardRenderViewResolvesA2UIWithoutHostDelegate() {
        val export = KuiklyRenderView(application, enablePreloadClass = false).kuiklyRenderExport
        assertTrue(export.createRenderView(A2UINestedScrollHostView.VIEW_NAME, application) is A2UINestedScrollHostView)
        assertTrue(export.createRenderView(A2UIScrollRenderView.VIEW_NAME, application) is A2UIScrollRenderView)
        assertTrue(export.createModule(A2UIBridgeModule.MODULE_NAME) is A2UIBridgeModule)
        assertNotSame(export.createModule(A2UIBridgeModule.MODULE_NAME), export.createModule(A2UIBridgeModule.MODULE_NAME))
    }

    @Test
    fun pageLocalFactoriesAreNeverReplaced() {
        val export = KuiklyRenderView(application, enablePreloadClass = false).kuiklyRenderExport
        val localView = KRView(application)
        val localModule = A2UIBridgeModule()
        export.renderViewExport("KRListView", { localView })
        export.renderViewExport("KRScrollView", { localView })
        export.renderViewExport(CUSTOM_VIEW, { localView })
        export.moduleExport(A2UIBridgeModule.MODULE_NAME) { localModule }
        A2UIAndroidCustomViewRegistry.register(CUSTOM_VIEW, { CustomView(it) })
        assertSame(localView, export.createRenderView("KRListView", application))
        assertSame(localView, export.createRenderView("KRScrollView", application))
        assertSame(localView, export.createRenderView(CUSTOM_VIEW, application))
        assertSame(localModule, export.createModule(A2UIBridgeModule.MODULE_NAME))
        assertNull(A2UIRenderExtension.renderViewFactory("KRListView"))
        assertNull(A2UIRenderExtension.renderViewFactory("KRScrollView"))
    }

    @Test
    fun dynamicRegistrationsReachExistingExportsAndUnregisterDoesNotDestroyViews() {
        val first = KuiklyRenderView(application, enablePreloadClass = false).kuiklyRenderExport
        val second = KuiklyRenderView(application, enablePreloadClass = false).kuiklyRenderExport
        assertNull(A2UIRenderExtension.renderViewFactory(CUSTOM_VIEW))
        A2UIAndroidCustomViewRegistry.register(CUSTOM_VIEW, { CustomView(it) })
        val existing = first.createRenderView(CUSTOM_VIEW, application) as CustomView
        assertTrue(second.createRenderView(CUSTOM_VIEW, application) is CustomView)
        A2UIAndroidCustomViewRegistry.unregister(CUSTOM_VIEW)
        assertNull(A2UIRenderExtension.renderViewFactory(CUSTOM_VIEW))
        assertThrows(KuiklyRenderViewExportException::class.java) { first.createRenderView(CUSTOM_VIEW, application) }
        assertFalse(existing.destroyed)
        A2UIAndroidCustomViewRegistry.register(CUSTOM_VIEW, { CustomView(it) })
        assertTrue(first.createRenderView(CUSTOM_VIEW, application) is CustomView)
    }

    @Test
    fun reservedNamesCannotReplaceSdkFactories() {
        A2UIAndroidCustomViewRegistry.register(A2UINestedScrollHostView.VIEW_NAME, { CustomView(it) })
        A2UIAndroidCustomViewRegistry.register(A2UIScrollRenderView.VIEW_NAME, { CustomView(it) })
        assertFalse(A2UIAndroidCustomViewRegistry.isRegistered(A2UINestedScrollHostView.VIEW_NAME))
        assertFalse(A2UIAndroidCustomViewRegistry.isRegistered(A2UIScrollRenderView.VIEW_NAME))
    }

    @Test
    fun applicationInstallIsIdempotentAndUninstallRemovesExtensionAndCallbacks() {
        KuiklyRenderExtensionRegistry.unregister(A2UIRenderExtension)
        A2UIAndroidNativeMethodHandler.install(application)
        A2UIAndroidNativeMethodHandler.install(application)
        assertEquals(1, application.callbackRegistrations)
        assertTrue(KuiklyRenderExtensionRegistry.moduleFactory(A2UIBridgeModule.MODULE_NAME) != null)
        A2UIAndroidNativeMethodHandler.uninstall()
        assertEquals(1, application.callbackUnregistrations)
        assertNull(KuiklyRenderExtensionRegistry.moduleFactory(A2UIBridgeModule.MODULE_NAME))
        A2UIAndroidNativeMethodHandler.install(application)
        assertEquals(2, application.callbackRegistrations)
        assertTrue(KuiklyRenderExtensionRegistry.moduleFactory(A2UIBridgeModule.MODULE_NAME) != null)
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
    fun callbackCleanupFailureDoesNotLeaveGlobalExtensionInstalled() {
        A2UIAndroidNativeMethodHandler.install(application)
        application.failUnregister = true
        assertThrows(IllegalStateException::class.java) { A2UIAndroidNativeMethodHandler.uninstall() }
        assertNull(KuiklyRenderExtensionRegistry.moduleFactory(A2UIBridgeModule.MODULE_NAME))
        application.failUnregister = false
        A2UIAndroidNativeMethodHandler.install(application)
        assertTrue(KuiklyRenderExtensionRegistry.moduleFactory(A2UIBridgeModule.MODULE_NAME) != null)
    }

    @Test
    fun failedInstallationPreservesItsErrorAndCleansUpExtension() {
        application.failRegister = true
        application.failUnregister = true
        val failure = assertThrows(IllegalStateException::class.java) {
            A2UIAndroidNativeMethodHandler.install(application)
        }
        assertEquals("register failed", failure.message)
        assertEquals("unregister failed", failure.suppressed.single().message)
        assertNull(KuiklyRenderExtensionRegistry.moduleFactory(A2UIBridgeModule.MODULE_NAME))
        application.failRegister = false
        application.failUnregister = false
        A2UIAndroidNativeMethodHandler.install(application)
        assertTrue(KuiklyRenderExtensionRegistry.moduleFactory(A2UIBridgeModule.MODULE_NAME) != null)
    }

    @Test
    fun localFactoryErrorsAreNotHiddenByTheGlobalExtension() {
        val export = KuiklyRenderView(application, enablePreloadClass = false).kuiklyRenderExport
        val failure = IllegalStateException("host factory failed")
        export.moduleExport(A2UIBridgeModule.MODULE_NAME) { throw failure }
        assertSame(failure, assertThrows(IllegalStateException::class.java) {
            export.createModule(A2UIBridgeModule.MODULE_NAME)
        })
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

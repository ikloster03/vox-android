package ru.vox.assistant.appfunctions

import android.content.Context
import android.os.Build
import android.os.CancellationSignal
import ru.vox.core.debug.VoxDebugLog
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * API 36 AppFunctionManager access via reflection so compileSdk 35 / API &lt; 36
 * never loads AppFunctions classes.
 */
object AppFunctionManagerBridge {
    private const val TAG = "VoxAppFunctions"
    private const val MANAGER_CLASS = "android.app.appfunctions.AppFunctionManager"
    private const val REQUEST_BUILDER = "android.app.appfunctions.ExecuteAppFunctionRequest\$Builder"
    private const val CALLBACK = "android.os.OutcomeReceiver"
    const val SERVICE_NAME = "app_function"
    const val PERMISSION = "android.permission.EXECUTE_APP_FUNCTIONS"

    fun manager(context: Context): Any? {
        if (Build.VERSION.SDK_INT < AppFunctionsStatus.MIN_SDK) return null
        return try {
            val clazz = Class.forName(MANAGER_CLASS)
            val service = context.applicationContext.getSystemService(SERVICE_NAME) ?: return null
            if (clazz.isInstance(service)) service else null
        } catch (t: Throwable) {
            VoxDebugLog.d(TAG, "AppFunctionManager unavailable: ${t.javaClass.simpleName}")
            null
        }
    }

    fun isManagerAvailable(context: Context): Boolean = manager(context) != null

    fun searchFunctions(context: Context, packageName: String): List<AppFunctionInfo> {
        val manager = manager(context) ?: return emptyList()
        return try {
            searchViaManager(manager, packageName)
        } catch (t: Throwable) {
            VoxDebugLog.d(TAG, "searchAppFunctions failed: ${t.javaClass.simpleName}")
            emptyList()
        }
    }

    fun execute(
        context: Context,
        packageName: String,
        functionId: String,
        parametersJson: String?,
        timeoutMs: Long = 20_000,
    ): ExecuteResult {
        val manager = manager(context)
            ?: return ExecuteResult.Failure("AppFunctionManager is not available on this device")
        return try {
            executeReflect(manager, packageName, functionId, parametersJson, timeoutMs)
        } catch (e: SecurityException) {
            ExecuteResult.Security(e.message.orEmpty())
        } catch (e: InvocationTargetException) {
            val cause = e.targetException ?: e.cause
            if (cause is SecurityException) {
                ExecuteResult.Security(cause.message.orEmpty())
            } else {
                ExecuteResult.Failure(cause?.message ?: e.message ?: "execute failed")
            }
        } catch (t: Throwable) {
            if (t.cause is SecurityException) {
                ExecuteResult.Security(t.cause?.message.orEmpty())
            } else {
                ExecuteResult.Failure(t.message ?: t.javaClass.simpleName)
            }
        }
    }

    sealed class ExecuteResult {
        data class Ok(val text: String) : ExecuteResult()
        data class Security(val detail: String) : ExecuteResult()
        data class Failure(val detail: String) : ExecuteResult()
    }

    private fun searchViaManager(manager: Any, packageName: String): List<AppFunctionInfo> {
        val searchMethod = manager.javaClass.methods.firstOrNull { it.name == "searchAppFunctions" }
            ?: return emptyList()
        val specClass = Class.forName("android.app.appfunctions.AppFunctionSearchSpec")
        val builderClass = Class.forName("android.app.appfunctions.AppFunctionSearchSpec\$Builder")
        val builder = builderClass.getDeclaredConstructor().newInstance()
        runCatching {
            builderClass.getMethod("setPackageNames", List::class.java)
                .invoke(builder, listOf(packageName))
        }
        val spec = builderClass.getMethod("build").invoke(builder)
        val future = searchMethod.invoke(manager, spec) ?: return emptyList()
        val result = future.javaClass.methods
            .firstOrNull { it.name == "get" && it.parameterCount <= 2 }
            ?.let { method ->
                if (method.parameterCount == 0) method.invoke(future)
                else method.invoke(future, 8L, TimeUnit.SECONDS)
            } ?: return emptyList()
        val iterable = result as? Iterable<*> ?: return emptyList()
        return iterable.mapNotNull { metadata ->
            if (metadata == null) return@mapNotNull null
            val pkg = readString(metadata, "getPackageName", "packageName")
            if (pkg != null && pkg != packageName) return@mapNotNull null
            val id = readString(metadata, "getName", "getFunctionIdentifier", "functionId")
                ?: return@mapNotNull null
            val description = readString(metadata, "getDescription", "description").orEmpty()
            AppFunctionInfo(id = id, description = description)
        }
    }

    private fun readString(target: Any, vararg names: String): String? {
        for (name in names) {
            runCatching {
                val method = target.javaClass.methods.firstOrNull {
                    it.name == name && it.parameterCount == 0
                } ?: return@runCatching
                val value = method.invoke(target)?.toString()?.trim().orEmpty()
                if (value.isNotEmpty()) return value
            }
        }
        return null
    }

    private fun executeReflect(
        manager: Any,
        packageName: String,
        functionId: String,
        parametersJson: String?,
        timeoutMs: Long,
    ): ExecuteResult {
        val request = buildRequest(packageName, functionId, parametersJson)
        val latch = CountDownLatch(1)
        val result = AtomicReference<ExecuteResult>()
        val outcomeClass = Class.forName(CALLBACK)
        val callback = Proxy.newProxyInstance(
            outcomeClass.classLoader,
            arrayOf(outcomeClass),
        ) { _, method, args ->
            when (method.name) {
                "onResult" -> {
                    result.set(ExecuteResult.Ok(stringifyResponse(args?.getOrNull(0))))
                    latch.countDown()
                    null
                }
                "onError" -> {
                    val error = args?.getOrNull(0)
                    if (error is SecurityException) {
                        result.set(ExecuteResult.Security(error.message.orEmpty()))
                    } else {
                        val msg = error?.let { err ->
                            runCatching {
                                err.javaClass.methods
                                    .firstOrNull { it.name == "getErrorMessage" && it.parameterCount == 0 }
                                    ?.invoke(err)?.toString()
                            }.getOrNull()
                                ?: err.toString()
                        } ?: "execute failed"
                        result.set(ExecuteResult.Failure(msg))
                    }
                    latch.countDown()
                    null
                }
                "equals" -> args?.getOrNull(0) === this
                "hashCode" -> System.identityHashCode(this)
                "toString" -> "AppFunctionCallback"
                else -> null
            }
        }
        val executor = Executor { runnable -> runnable.run() }
        val signal = CancellationSignal()
        val execute = manager.javaClass.methods.first { method ->
            method.name == "executeAppFunction" && method.parameterCount == 4
        }
        execute.invoke(manager, request, executor, signal, callback)
        val finished = latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        if (!finished) {
            signal.cancel()
            return ExecuteResult.Failure("App function timed out")
        }
        return result.get() ?: ExecuteResult.Failure("App function returned no result")
    }

    private fun buildRequest(packageName: String, functionId: String, parametersJson: String?): Any {
        val builderClass = Class.forName(REQUEST_BUILDER)
        val builder = builderClass
            .getConstructor(String::class.java, String::class.java)
            .newInstance(packageName, functionId)
        val document = buildDocument(parametersJson)
        if (document != null) {
            builderClass.getMethod("setParameters", document.javaClass)
                .invoke(builder, document)
        }
        return builderClass.getMethod("build").invoke(builder)
    }

    private fun buildDocument(parametersJson: String?): Any? {
        val bag = AppFunctionsJsonParams.parse(parametersJson)
        if (bag.strings.isEmpty() && bag.longs.isEmpty() &&
            bag.doubles.isEmpty() && bag.booleans.isEmpty()
        ) {
            return null
        }
        val builderClass = Class.forName("android.app.appsearch.GenericDocument\$Builder")
        val builder = builderClass
            .getConstructor(String::class.java, String::class.java, String::class.java)
            .newInstance("", "params", "VoxAppFunctionParams")
        bag.strings.forEach { (key, values) ->
            builderClass.getMethod("setPropertyString", String::class.java, Array<String>::class.java)
                .invoke(builder, key, values.toTypedArray())
        }
        bag.longs.forEach { (key, values) ->
            builderClass.getMethod("setPropertyLong", String::class.java, LongArray::class.java)
                .invoke(builder, key, values.toLongArray())
        }
        bag.doubles.forEach { (key, values) ->
            builderClass.getMethod("setPropertyDouble", String::class.java, DoubleArray::class.java)
                .invoke(builder, key, values.toDoubleArray())
        }
        bag.booleans.forEach { (key, values) ->
            builderClass.getMethod("setPropertyBoolean", String::class.java, BooleanArray::class.java)
                .invoke(builder, key, values.toBooleanArray())
        }
        return builderClass.getMethod("build").invoke(builder)
    }

    private fun stringifyResponse(response: Any?): String {
        if (response == null) return "{}"
        return runCatching {
            val doc = response.javaClass.methods
                .firstOrNull { it.name == "getResultDocument" && it.parameterCount == 0 }
                ?.invoke(response) ?: return@runCatching response.toString()
            val names = doc.javaClass.methods
                .firstOrNull { it.name == "getPropertyNames" && it.parameterCount == 0 }
                ?.invoke(doc) as? Collection<*>
            if (names.isNullOrEmpty()) return@runCatching doc.toString()
            buildString {
                append('{')
                names.forEachIndexed { index, name ->
                    if (index > 0) append(',')
                    val key = name?.toString().orEmpty()
                    val value = doc.javaClass.methods
                        .firstOrNull { it.name == "getProperty" && it.parameterCount == 1 }
                        ?.invoke(doc, key)
                    append('"').append(key).append('"').append(':')
                    append(value?.toString() ?: "null")
                }
                append('}')
            }
        }.getOrElse { response.toString() }
    }
}

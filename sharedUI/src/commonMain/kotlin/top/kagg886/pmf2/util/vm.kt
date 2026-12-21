package top.kagg886.pmf2.util

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.orbitmvi.orbit.OrbitContainer
import org.orbitmvi.orbit.OrbitContainerHost
import org.orbitmvi.orbit.annotation.OrbitDsl
import org.orbitmvi.orbit.annotation.OrbitInternal
import org.orbitmvi.orbit.syntax.Syntax
import org.orbitmvi.orbit.viewmodel.orbitContainer
import kotlin.coroutines.CoroutineContext
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

abstract class BaseViewModel<State : Any, Effect : Any>(
    val name: String = "anonymous:${Uuid.random()}",
    initial: State,
) : ViewModel(), OrbitContainerHost<State, State, Effect> {

    val logger = Logger.withTag(name)

    abstract suspend fun Syntax<State, Effect>.init()

    @OptIn(OrbitInternal::class)
    override val container: OrbitContainer<State, State, Effect> = orbitContainer(
        initialState = initial,
        buildSettings = {
            exceptionHandler = CoroutineExceptionHandler { context, throwable ->
                if (throwable !is CancellationException) {
                    logger.e("unhandled exception caught in $context.", throwable)
                } else {
                    logger.d("coroutine has been cancelled. $context")
                }
                throw throwable
            }
        },
    ) {
        logger.d("prepare for init viewmodel")
        withContext(ParentIntentElement("onCreate")) {
            init()
        }
        logger.d("viewmodel init success. state: $state")

        viewModelScope.launch {
            this@orbitContainer.containerContext.stateFlow.collect {
                logger.d("state changed. state: $it")
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        logger.d("viewmodel has been cleared")
    }

    override fun addCloseable(closeable: AutoCloseable) {
        super.addCloseable(closeable)
        logger.d("register close-handler: $closeable")
    }
}

data class ParentIntentElement(val tag: String) : CoroutineContext.Element {
    companion object Key : CoroutineContext.Key<ParentIntentElement>
    override val key get() = Key
}

@OrbitDsl
fun <S : Any, SE : Any> BaseViewModel<S, SE>.intent(
    tag: String,
    registerIdling: Boolean = true,
    transformer: suspend Syntax<S, SE>.() -> Unit,
): Job {
    logger.v { "intent prepare dispatch: [$tag], registerIdling=$registerIdling" }
    val job = try {
        intent(registerIdling) {
            logger.v { "intent prepare execute: [$tag]" }
            val start = TimeSource.Monotonic.markNow()
            try {
                withContext(ParentIntentElement(tag)) {
                    transformer()
                }
            } catch (e: CancellationException) {
                logger.d { "intent execute cancelled: [$tag] after ${start.elapsedNow()}" }
                throw e
            } catch (e: Throwable) {
                logger.e(e) { "intent execute failed: [$tag] after ${start.elapsedNow()}" }
                throw e
            }
            logger.v { "intent execute success: [$tag] in ${start.elapsedNow()}" }
        }
    } catch (e: CancellationException) {
        logger.d { "intent dispatch cancelled: [$tag]" }
        throw e
    } catch (e: Throwable) {
        logger.e(e) { "intent dispatch failed: [$tag]" }
        throw e
    }
    logger.v { "intent dispatch success: [$tag], job=$job" }
    return job
}

@OrbitDsl
suspend fun <S : Any, SE : Any> BaseViewModel<S, SE>.subIntent(
    tag: String,
    transformer: suspend Syntax<S, SE>.() -> Unit,
) {
    val parent = currentCoroutineContext()[ParentIntentElement]?.tag
    val path = if (parent == null) tag else "$parent -> $tag"
    logger.v { "subintent prepare dispatch: [$path]" }
    var start: TimeMark? = null
    try {
        withContext(ParentIntentElement(path)) {
            subIntent {
                logger.v { "subintent prepare execute: [$path]" }
                val mark = TimeSource.Monotonic.markNow()
                start = mark
                transformer()
                logger.v { "subintent execute success: [$path] in ${mark.elapsedNow()}" }
            }
        }
    } catch (e: CancellationException) {
        val elapsed = start?.elapsedNow()
        if (elapsed == null) logger.d { "subintent dispatch cancelled: [$path]" }
        else logger.d { "subintent execute cancelled: [$path] after $elapsed" }
        throw e
    } catch (e: Throwable) {
        val elapsed = start?.elapsedNow()
        if (elapsed == null) logger.e(e) { "subintent dispatch failed: [$path]" }
        else logger.e(e) { "subintent execute failed: [$path] after $elapsed" }
        throw e
    }
}

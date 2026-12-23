package io.github.imalpacat.sesame.core.state

import io.github.imalpacat.sesame.core.state.AuthPhase.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Holds the current state and refuses transitions the flow should never make.
 *
 * Resting states may be entered from anywhere (Wi-Fi can drop at any moment). Working states can only be
 * reached from their legitimate predecessors, so a late callback from an old run cannot, for example,
 * jump back to [Submitting] after the network has changed.
 */
public class AuthStateMachine(initial: AuthState = AuthState(NotConfigured)) {
    private val mutable = MutableStateFlow(initial)
    public val state: StateFlow<AuthState> = mutable.asStateFlow()

    public fun moveTo(next: AuthState) {
        while (true) {
            val current = mutable.value
            check(canMove(current.phase, next.phase)) { "Illegal transition ${current.phase} -> ${next.phase}" }
            if (mutable.compareAndSet(current, next)) return
        }
    }

    public companion object {
        private val predecessors: Map<AuthPhase, Set<AuthPhase>> = mapOf(
            DiscoveringPortal to setOf(SignInRequired),
            PreparingForm to setOf(DiscoveringPortal),
            RequestingCode to setOf(PreparingForm, AwaitingCode),
            AwaitingCode to setOf(PreparingForm, RequestingCode, Submitting),
            VerifyingCode to setOf(AwaitingCode),
            Submitting to setOf(VerifyingCode),
            VerifyingInternet to setOf(Submitting),
            Authenticated to setOf(VerifyingInternet),
            SignInRequired to setOf(CheckingNetwork, Expired),
            AwaitingPortalApproval to setOf(DiscoveringPortal)
        )

        public fun canMove(from: AuthPhase, to: AuthPhase): Boolean = from == to || predecessors[to]?.contains(from) ?: true
    }
}

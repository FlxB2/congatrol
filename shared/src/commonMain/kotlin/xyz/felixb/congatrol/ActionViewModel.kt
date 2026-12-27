package xyz.felixb.congatrol

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import xyz.felixb.congatrol.data.Connection
import xyz.felixb.congatrol.data.RobotRepository
import xyz.felixb.congatrol.data.RobotStatus

/** What the round button beside the tab bar does right now. */
sealed interface ActionUiState {
    /** No robot to tell, or one that is being driven by hand. */
    data object Unavailable : ActionUiState

    data object Start : ActionUiState

    /** Told to start, and not off yet. */
    data object Starting : ActionUiState

    data object Pause : ActionUiState

    data object Resume : ActionUiState
}

/** The one thing to do from anywhere: set the robot off, or hold it. */
class ActionViewModel(
    private val repository: RobotRepository,
) : ViewModel() {
    val state: StateFlow<ActionUiState> =
        combine(repository.connection, repository.starting) { connection, starting ->
            val status = (connection as? Connection.Connected)?.robot?.state?.status
            when {
                status == null || status == RobotStatus.ManualControl -> ActionUiState.Unavailable
                starting -> ActionUiState.Starting
                status == RobotStatus.Cleaning || status == RobotStatus.Returning || status == RobotStatus.Moving -> ActionUiState.Pause
                status == RobotStatus.Paused -> ActionUiState.Resume
                else -> ActionUiState.Start
            }
            // The upstream asks the robot every two seconds, so it only runs while somebody looks.
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MILLIS), ActionUiState.Unavailable)

    fun onClick() {
        viewModelScope.launch {
            when (state.value) {
                ActionUiState.Start -> repository.cleanEverything()
                ActionUiState.Resume -> repository.start()
                ActionUiState.Pause -> repository.pause()
                ActionUiState.Unavailable, ActionUiState.Starting -> Unit
            }
        }
    }

    private companion object {
        const val STOP_AFTER_MILLIS = 5_000L
    }
}

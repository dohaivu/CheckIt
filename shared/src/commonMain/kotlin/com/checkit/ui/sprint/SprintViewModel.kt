package com.checkit.ui.sprint

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.checkit.domain.SprintState
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** App-level sprint surface used by the app shell and completion dialogs. */
class SprintViewModel(
    private val holder: SprintUiHolder
) : ViewModel() {
    val state: StateFlow<SprintState> = holder.state

    suspend fun startSprintByItemId(itemId: String?): Boolean = holder.startSprintByItemId(itemId)

    fun pauseSprint() = holder.pauseSprint()

    fun resumeSprint() = holder.resumeSprint()

    fun completeSprint() = holder.completeSprint()

    fun dismissFinishedSprint() = holder.dismissFinishedSprint()

    fun upgradeToPomodoro() {
        viewModelScope.launch { holder.upgradeToPomodoro() }
    }

    fun saveSprintAsWin() {
        viewModelScope.launch { holder.saveSprintAsWin() }
    }

    fun startBreak() {
        viewModelScope.launch { holder.startBreak() }
    }

    fun continueSprint() {
        viewModelScope.launch { holder.continueSprint() }
    }

    fun startNextPomodoro() {
        viewModelScope.launch { holder.startNextPomodoro() }
    }
}

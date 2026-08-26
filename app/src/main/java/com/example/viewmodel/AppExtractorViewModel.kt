package com.example.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppInfo
import com.example.data.AppRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AppExtractorViewModel : ViewModel() {
    sealed class UiState {
        object Loading : UiState()
        data class Success(val apps: List<AppInfo>) : UiState()
        data class Error(val message: String) : UiState()
    }

    private val _uiState = MutableStateFlow<UiState>(UiState.Loading)
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _extractingStatus = MutableStateFlow<String?>(null)
    val extractingStatus: StateFlow<String?> = _extractingStatus.asStateFlow()

    
    enum class AppFilter {
        ALL, USER, SYSTEM
    }

    private val _currentFilter = MutableStateFlow(AppFilter.ALL)
    val currentFilter: StateFlow<AppFilter> = _currentFilter.asStateFlow()

    private var allApps = listOf<AppInfo>()

    fun loadApps(context: Context) {
        viewModelScope.launch {
            _uiState.value = UiState.Loading
            try {
                allApps = AppRepository.getInstalledApps(context)
                filterApps()
            } catch (e: Exception) {
                _uiState.value = UiState.Error(e.message ?: "Unknown error")
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
        filterApps()
    }

    fun updateFilter(filter: AppFilter) {
        _currentFilter.value = filter
        filterApps()
    }

    private fun filterApps() {
        val query = _searchQuery.value.lowercase()
        val filter = _currentFilter.value
        val filtered = allApps.filter { app ->
            val matchesSearch = query.isEmpty() || app.name.lowercase().contains(query) || app.packageName.lowercase().contains(query)
            val matchesFilter = when (filter) {
                AppFilter.ALL -> true
                AppFilter.USER -> !app.isSystemApp
                AppFilter.SYSTEM -> app.isSystemApp
            }
            matchesSearch && matchesFilter
        }
        _uiState.value = UiState.Success(filtered)
    }

    fun extractApp(context: Context, app: AppInfo) {
        viewModelScope.launch {
            _extractingStatus.value = "正在提取 ${app.name}..."
            val result = AppRepository.extractApp(context, app)
            if (result.isSuccess) {
                _extractingStatus.value = "已保存至: Download 目录\n(${result.getOrNull()?.substringAfterLast("/")})"
            } else {
                _extractingStatus.value = "提取失败: ${result.exceptionOrNull()?.message}"
            }
            delay(4000)
            _extractingStatus.value = null
        }
    }
}

package io.github.keaidang.librelocus.ui.screen.managedata

import io.github.keaidang.librelocus.data.db.CompleteLocation
import io.github.keaidang.librelocus.data.db.CompleteCollectionRoute

data class ManageDataUiState(
    val dataList: List<CompleteLocation> = emptyList(),
    val collectionRoutes: List<CompleteCollectionRoute> = emptyList(),
    val isLoading: Boolean = false
)

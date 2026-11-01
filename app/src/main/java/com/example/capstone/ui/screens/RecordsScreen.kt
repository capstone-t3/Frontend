package com.example.capstone.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.capstone.model.RecordFilter
import com.example.capstone.model.RecordItem
import com.example.capstone.ui.components.AppChip
import com.example.capstone.ui.components.AppHeader
import com.example.capstone.ui.components.BottomTabBar
import com.example.capstone.ui.components.EmptyMessage
import com.example.capstone.ui.components.MainTab
import com.example.capstone.ui.components.RecordRow
import com.example.capstone.ui.components.ScreenLayout
import com.example.capstone.ui.theme.CapstoneTheme

/** 10. 기록 목록 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecordsScreen(
    records: List<RecordItem>,
    selectedFilter: RecordFilter,
    onFilterChange: (RecordFilter) -> Unit,
    onRecordClick: (RecordItem) -> Unit,
    onTabSelect: (MainTab) -> Unit,
) {
    val filtered = selectedFilter.result?.let { r -> records.filter { it.result == r } } ?: records

    ScreenLayout(
        header = { AppHeader(title = "기록") },
        contentSpacing = 12.dp,
        bottomBar = { BottomTabBar(selected = MainTab.RECORDS, onSelect = onTabSelect) },
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RecordFilter.entries.forEach { filter ->
                AppChip(
                    label = filter.label,
                    selected = filter == selectedFilter,
                    onClick = { onFilterChange(filter) },
                )
            }
        }
        if (filtered.isEmpty()) {
            EmptyMessage("기록이 없어요.")
        } else {
            filtered.forEach { record ->
                RecordRow(record = record, onClick = { onRecordClick(record) })
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun RecordsScreenPreview() {
    CapstoneTheme {
        RecordsScreen(
            records = emptyList(),
            selectedFilter = RecordFilter.ALL,
            onFilterChange = {},
            onRecordClick = {},
            onTabSelect = {},
        )
    }
}

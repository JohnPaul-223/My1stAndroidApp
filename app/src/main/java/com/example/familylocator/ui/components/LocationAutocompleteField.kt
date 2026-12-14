package com.example.familylocator.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.familylocator.model.GeoPoint
import com.example.familylocator.utils.LocationSuggestion
import com.example.familylocator.utils.LocationSuggestionProvider
import kotlinx.coroutines.delay

@Composable
fun LocationAutocompleteField(
    value: String,
    onValueChange: (String) -> Unit,
    onLocationSelected: (String, GeoPoint) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    leadingIcon: ImageVector? = null,
    singleLine: Boolean = true
) {
    val context = LocalContext.current
    var suggestions by remember { mutableStateOf(emptyList<LocationSuggestion>()) }
    var isSearching by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var selectedAddress by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(value) {
        val query = value.trim()
        if (query == selectedAddress) {
            suggestions = emptyList()
            expanded = false
            isSearching = false
            return@LaunchedEffect
        }
        if (query.length < 3) {
            suggestions = emptyList()
            expanded = false
            isSearching = false
            return@LaunchedEffect
        }

        delay(450)
        isSearching = true
        val results = LocationSuggestionProvider.search(context, query)
        if (value.trim() == query) {
            suggestions = results
            expanded = results.isNotEmpty()
        }
        isSearching = false
    }

    Column(modifier = modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = {
                selectedAddress = null
                onValueChange(it)
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(label) },
            placeholder = placeholder?.let { hint -> ({ Text(hint) }) },
            leadingIcon = leadingIcon?.let { image ->
                { androidx.compose.material3.Icon(imageVector = image, contentDescription = null) }
            },
            trailingIcon = {
                if (isSearching) {
                    CircularProgressIndicator(
                        modifier = Modifier.widthIn(max = 20.dp),
                        strokeWidth = 2.dp
                    )
                }
            },
            singleLine = singleLine
        )

        DropdownMenu(
            expanded = expanded && suggestions.isNotEmpty(),
            onDismissRequest = { expanded = false },
            modifier = Modifier.widthIn(min = 240.dp, max = 360.dp)
        ) {
            suggestions.forEach { suggestion ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = suggestion.address,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    onClick = {
                        selectedAddress = suggestion.address
                        suggestions = emptyList()
                        expanded = false
                        onLocationSelected(suggestion.address, suggestion.point)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

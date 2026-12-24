package com.openwatch.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.openwatch.app.R
import com.openwatch.core.Contact

@Composable
fun ContactsScreen(
    contacts: List<Contact>,
    connected: Boolean,
    sosEnabled: Boolean = true,
    syncSupported: Boolean = true,
    onAdd: (String, String) -> Unit,
    onDelete: (Int) -> Unit,
    onSync: () -> Unit,
    onSos: (Contact) -> Unit,
) {
    var addDialog by remember { mutableStateOf(false) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            SectionCard {
                Text(
                    text = stringResource(if (syncSupported) R.string.contacts_hint else R.string.contacts_sync_unsupported),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (syncSupported) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { addDialog = true },
                        enabled = connected && contacts.size < 50,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.add_contact))
                    }
                    OutlinedButton(
                        onClick = onSync,
                        enabled = connected && syncSupported,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.sync_contacts))
                    }
                }
            }
        }
        if (contacts.isEmpty()) {
            item { EmptyHint(stringResource(R.string.contacts_empty)) }
        } else {
            itemsIndexed(contacts) { index, contact ->
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(text = contact.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = contact.number,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (sosEnabled) {
                            OutlinedButton(onClick = { onSos(contact) }, enabled = connected) {
                                Text(stringResource(R.string.sos_button))
                            }
                        }
                        IconButton(onClick = { onDelete(index) }) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete))
                        }
                    }
                }
            }
        }
    }
    if (addDialog) {
        var name by remember { mutableStateOf("") }
        var number by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { addDialog = false },
            title = { Text(stringResource(R.string.add_contact)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.contact_name)) },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = number,
                        onValueChange = { number = it },
                        label = { Text(stringResource(R.string.contact_phone)) },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        addDialog = false
                        onAdd(name, number)
                    },
                ) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { addDialog = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

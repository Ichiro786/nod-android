package io.github.ichiro786.nodandroid.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.ichiro786.nodandroid.data.*

@Composable
internal fun PreparedScreen(
    id: String,
    home: Home,
    repository: CompanionRepository,
    padding: PaddingValues,
) {
    val read = workRead(repository, id to home.online) { repository.prepared(id) }
    val data = read.value
    val context = LocalContext.current
    val links = rememberWorkAction()
    LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxSize(), contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Text("Prepared work", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
            WorkError("Couldn’t load this prepared work.".takeIf { read.error }) { read.retry++ }
            if (data == null && !read.error) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (data != null) {
            item {
                Panel {
                    Text(home.workText(data.title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                    Text("Updated ${local(data.updatedAt)}", style = MaterialTheme.typography.bodyMedium)
                    when (data.state) {
                        "resolved" -> Text("Resolved")
                        "dismissed" -> Text("Dismissed")
                    }
                    SelectionContainer { Text(home.workText(data.draft)) }
                }
            }
            if (data.unknowns.isNotEmpty()) item {
                Panel {
                    Text("Needs checking", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    data.unknowns.forEach { Text(home.workText(it)) }
                }
            }
            if (data.sources.isNotEmpty()) item {
                Panel {
                    Text("Sources", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    WorkError(links.error)
                    data.sources.forEach { source ->
                        val url = source.url?.takeIf { httpsAddress(it) != null && repository.safeInput(it) &&
                            home.verification.isEmpty() && !sensitive.containsMatchIn(it) }
                        if (url == null) Text(home.workText(source.label))
                        else TextButton({
                            if (!openModelLink(context, url)) links.error = "Couldn’t open this source."
                        }) { Text(home.workText(source.label)) }
                    }
                }
            }
        }
    }
}

import re

with open("app/src/main/java/com/example/ui/AppExtractorScreen.kt", "r") as f:
    content = f.read()

content = content.replace("import androidx.compose.ui.Alignment", "import androidx.compose.animation.*\nimport androidx.compose.animation.core.*\nimport androidx.compose.ui.Alignment")

# Wrap when(uiState) in AnimatedContent
old_when = "            when (val state = uiState) {"
new_when = """            AnimatedContent(
                targetState = uiState,
                transitionSpec = {
                    fadeIn(animationSpec = tween(500)) togetherWith fadeOut(animationSpec = tween(500))
                },
                label = "UiStateAnimation"
            ) { state ->
                when (state) {"""
content = content.replace(old_when, new_when)

# Close AnimatedContent block before the outer Column ends
# In AppExtractorScreen, the when block is the last element in the Column.
# We'll use a regex to replace it properly.
import re
content = re.sub(r'                is AppExtractorViewModel\.UiState\.Error -> \{\n                    Box\(modifier = Modifier\.fillMaxSize\(\), contentAlignment = Alignment\.Center\) \{\n                        Text\("获取应用列表失败: \$\{state\.message\}", color = MaterialTheme\.colorScheme\.error\)\n                    \}\n                \}\n            \}',
r'''                is AppExtractorViewModel.UiState.Error -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("获取应用列表失败: ${state.message}", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            }''', content)

# Add animateItem() to LazyColumn items
old_items = """                        items(state.apps, key = { it.packageName }) { app ->
                            AppItem(
                                app = app,
                                onExtractClick = { viewModel.extractApp(context, app) }
                            )
                        }"""
new_items = """                        items(state.apps, key = { it.packageName }) { app ->
                            Box(modifier = Modifier.animateItem()) {
                                AppItem(
                                    app = app,
                                    onExtractClick = { viewModel.extractApp(context, app) }
                                )
                            }
                        }"""
content = content.replace(old_items, new_items)

# Add crossfade to AsyncImage/Image ? We are using a basic Image with iconDrawable. 
# We can use Crossfade for the icon loading!
old_icon_if = """            if (iconDrawable != null) {
                Image(
                    bitmap = iconDrawable!!.toBitmap().asImageBitmap(),
                    contentDescription = app.name,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                )
            }"""

new_icon_crossfade = """            Crossfade(targetState = iconDrawable, label = "icon_crossfade") { icon ->
                if (icon != null) {
                    Image(
                        bitmap = icon.toBitmap().asImageBitmap(),
                        contentDescription = app.name,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    )
                }
            }"""
content = content.replace(old_icon_if, new_icon_crossfade)

with open("app/src/main/java/com/example/ui/AppExtractorScreen.kt", "w") as f:
    f.write(content)

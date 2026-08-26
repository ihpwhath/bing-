import re

with open("app/src/main/java/com/example/ui/WallpaperScreen.kt", "r") as f:
    content = f.read()

# Add imports for animations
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

# Find the end of the when block to close AnimatedContent
# The when block ends right before "Spacer(modifier = Modifier.height(24.dp))"
old_spacer = "            Spacer(modifier = Modifier.height(24.dp))"
new_spacer = "            }\n            Spacer(modifier = Modifier.height(24.dp))"
content = content.replace(old_spacer, new_spacer)

# animateContentSize for the apply button
old_button = """                    Button(
                        onClick = { viewModel.applyWallpaperNow(context) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.isSettingWallpaper
                    ) {"""
new_button = """                    Button(
                        onClick = { viewModel.applyWallpaperNow(context) },
                        modifier = Modifier.fillMaxWidth().animateContentSize(),
                        enabled = !state.isSettingWallpaper
                    ) {"""
content = content.replace(old_button, new_button)

# Also apply animateContentSize to the whole column inside Success card
old_success_card_col = "                        Column {"
new_success_card_col = "                        Column(modifier = Modifier.animateContentSize()) {"
content = content.replace(old_success_card_col, new_success_card_col)

# Crossfade for AsyncImage is built-in if we use model = ImageRequest.Builder(context).data(state.imageFile).crossfade(true).build()
# But let's just use crossfade modifier for AsyncImage if possible, or just the fact that it's in AnimatedContent is good.

with open("app/src/main/java/com/example/ui/WallpaperScreen.kt", "w") as f:
    f.write(content)

package com.example.english.ui.screens.study

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.example.english.EnglishApp
import com.example.english.ui.screens.question_practice.DeckSessionSetup

@Composable
fun StudySetupScreen(
    navController: NavController,
    deckId: Long
) {
    val application = LocalContext.current.applicationContext as EnglishApp

    // 使用 remember 缓存 Repository，避免重组时重复创建
    val deckRepository = remember {
        application.services.decks
    }

    val viewModel: StudySetupViewModel = viewModel(
        factory = remember { StudySetupViewModelFactory(deckRepository) }
    )

    val deck by viewModel.deck.collectAsState()
    val wordCount by viewModel.wordCount.collectAsState()
    LaunchedEffect(deckId) { viewModel.loadDeck(deckId) }
    DeckSessionSetup(navController, deckId, deck, wordCount, words=true)
}

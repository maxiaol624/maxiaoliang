package com.maxiaol624.wordtrail

import android.database.sqlite.SQLiteException
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.maxiaol624.wordtrail.databinding.ActivityLookupBinding
import com.maxiaol624.wordtrail.databinding.LookupResultBinding
import com.maxiaol624.wordtrail.lookup.Definition
import com.maxiaol624.wordtrail.lookup.LookupState
import com.maxiaol624.wordtrail.lookup.LookupViewModel
import com.maxiaol624.wordtrail.lookup.OnlineDictionary
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class LookupActivity : AppCompatActivity() {
    private lateinit var binding: ActivityLookupBinding
    private val lookup by lazy { ViewModelProvider(this)[LookupViewModel::class.java] }
    private val catalog by lazy { ViewModelProvider(this)[CatalogViewModel::class.java] }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLookupBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applySystemBarPadding(binding.root)
        binding.back.setOnClickListener { finish() }
        binding.search.setOnClickListener { search() }
        binding.query.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEARCH) {
                search()
                true
            } else false
        }
        listOf(binding.apple, binding.journey, binding.explore).forEach { button ->
            button.setOnClickListener {
                binding.query.setText(button.text)
                binding.query.setSelection(button.text.length)
                search()
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { lookup.state.collect(::render) }
        }
    }

    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        // Restoring the input after rotation must not clear the retained results.
        binding.query.doAfterTextChanged {
            binding.query.error = null
            lookup.clearResults()
        }
    }

    private fun search() {
        val term = binding.query.text.toString().trim()
        if (!OnlineDictionary.valid(term)) {
            binding.query.error = getString(R.string.lookup_invalid)
            binding.query.requestFocus()
            return
        }
        WindowCompat.getInsetsController(window, binding.root).hide(WindowInsetsCompat.Type.ime())
        binding.query.clearFocus()
        lookup.search(term)
    }

    private fun render(state: LookupState) {
        binding.suggestions.isVisible = state == LookupState.Idle
        binding.search.isEnabled = state != LookupState.Loading
        binding.search.setText(if (state == LookupState.Failed) R.string.lookup_retry else R.string.lookup_search)
        binding.results.removeAllViews()
        binding.status.text = when (state) {
            LookupState.Idle -> getString(R.string.lookup_suggested)
            LookupState.Loading -> getString(R.string.lookup_loading)
            LookupState.Failed -> getString(R.string.lookup_failed)
            is LookupState.Results -> {
                state.words.forEach { word ->
                    val card = LookupResultBinding.inflate(layoutInflater, binding.results, false)
                    card.term.text = word.term
                    card.meaning.text = word.meaning
                    card.save.setOnClickListener { chooseBook(word) }
                    binding.results.addView(card.root)
                }
                if (state.words.isEmpty()) getString(R.string.lookup_empty)
                else getString(R.string.lookup_results, state.words.size)
            }
        }
    }

    private fun chooseBook(word: Definition) {
        lifecycleScope.launch {
            val books = try {
                catalog.books.first()
            } catch (_: SQLiteException) {
                Toast.makeText(this@LookupActivity, R.string.catalog_read_failed, Toast.LENGTH_SHORT).show()
                return@launch
            }
            if (isFinishing || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@launch
            if (books.isEmpty()) {
                newBook(word)
                return@launch
            }
            val options = books.map { it.name } + getString(R.string.lookup_create)
            AlertDialog.Builder(this@LookupActivity)
                .setTitle(getString(R.string.lookup_book, word.term))
                .setItems(options.toTypedArray()) { _, index ->
                    val book = books.getOrNull(index)
                    if (book == null) newBook(word)
                    else lifecycleScope.launch {
                        try {
                            if (catalog.addWord(book.id, word.term, word.meaning)) saved(word, book.name)
                            else Toast.makeText(this@LookupActivity, R.string.word_exists, Toast.LENGTH_SHORT).show()
                        } catch (_: SQLiteException) {
                            Toast.makeText(this@LookupActivity, R.string.catalog_save_failed, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                .setNegativeButton(R.string.lookup_cancel, null)
                .show()
        }
    }

    private fun newBook(word: Definition) {
        val input = EditText(this).apply {
            setSingleLine()
            filters = arrayOf(android.text.InputFilter.LengthFilter(80))
            setHint(R.string.book_name)
            setText(R.string.lookup_first_book)
            selectAll()
        }
        val padding = resources.getDimensionPixelSize(R.dimen.catalog_padding)
        val dialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.lookup_book, word.term))
            .setView(android.widget.FrameLayout(this).apply {
                setPadding(padding, 0, padding, 0)
                addView(input)
            })
            .setPositiveButton(R.string.lookup_create, null)
            .setNegativeButton(R.string.lookup_cancel, null)
            .show()
        val save = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        save.setOnClickListener {
            val name = input.text.toString().trim()
            if (name.isEmpty()) {
                input.error = getString(R.string.required_field)
                return@setOnClickListener
            }
            save.isEnabled = false
            lifecycleScope.launch {
                try {
                    if (catalog.addBookWithWord(name, word.term, word.meaning) == -1L) {
                        input.error = getString(R.string.book_exists)
                    } else {
                        dialog.dismiss()
                        saved(word, name)
                    }
                } catch (_: SQLiteException) {
                    input.error = getString(R.string.catalog_save_failed)
                } finally {
                    save.isEnabled = true
                }
            }
        }
    }

    private fun saved(word: Definition, book: String) {
        Toast.makeText(this, getString(R.string.lookup_saved, word.term, book), Toast.LENGTH_LONG).show()
    }
}

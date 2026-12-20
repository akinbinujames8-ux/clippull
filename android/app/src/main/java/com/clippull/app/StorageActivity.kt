package com.clippull.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class StorageActivity : Activity() {
    private lateinit var palette: Palette
    private lateinit var root: LinearLayout
    private lateinit var freeValue: TextView
    private lateinit var freeCaption: TextView
    private lateinit var deviceBar: ProgressBar
    private lateinit var libraryValue: TextView
    private lateinit var librarySummary: TextView
    private lateinit var tempValue: TextView
    private lateinit var folderValue: TextView
    private lateinit var folderCaption: TextView
    private lateinit var folderMode: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = AppTheme.palette(this)
        AppTheme.applyWindow(this, palette)
        DownloadManager.init(applicationContext)
        buildUi()
        setContentView(root)
        AppTheme.applyInsets(root)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun buildUi() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(28))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(
            iconButton(R.drawable.ic_arrow_back, palette, backgroundTint = palette.panel, content = "Back").apply {
                setOnClickListener { finish() }
            },
        )
        header.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), 0, 0, 0)
                addView(uiLabel("Storage", 25f, palette.text, bold = true))
                addView(uiLabel("Space & files on this device", 12f, palette.muted).apply { setPadding(0, dp(3), 0, 0) })
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        content.addView(header)

        // Storage hero
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = brandGradient(24)
            setPadding(dp(18), dp(16), dp(18), dp(17))
        }
        hero.addView(
            uiLabel("DEVICE STORAGE", 10.5f, Brand.MINT, bold = true).apply {
                letterSpacing = 0.14f
            },
        )
        freeValue = uiLabel("—", 32f, 0xFFFFFFFF.toInt(), bold = true).apply {
            setPadding(0, dp(8), 0, 0)
        }
        hero.addView(freeValue)
        freeCaption = uiLabel("", 12f, 0xCCFFFFFF.toInt()).apply {
            setPadding(0, dp(2), 0, 0)
        }
        hero.addView(freeCaption)
        deviceBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = ColorStateList.valueOf(0xFFFFFFFF.toInt())
            progressBackgroundTintList = ColorStateList.valueOf(0x44FFFFFF)
        }
        hero.addView(
            deviceBar,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(14)
            },
        )
        hero.addView(
            uiLabel("Space used by all apps and files on this device", 10.5f, 0xB3FFFFFF.toInt()).apply {
                setPadding(0, dp(7), 0, 0)
            },
        )
        content.addView(hero, topParams(20))

        // Stats grid
        val grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(statCell("Library items") { libraryValue = it }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
            addView(statCell("Temporary files") { tempValue = it }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        grid.addView(row1)
        content.addView(grid, topParams(12))

        // Library card
        content.addView(sectionTitle("Your library"), topParams(22))
        val libraryCard = card()
        libraryCard.addView(
            rowWithIcon(
                R.drawable.ic_library,
                "Saved videos",
                "Play, share or trim from your library",
                librarySummary,
            ),
        )
        val libButtons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }
        libButtons.addView(
            uiButton("Open library", palette, primary = true).apply {
                setOnClickListener { openLibrary() }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) },
        )
        libButtons.addView(
            uiButton("History", palette, primary = false).apply {
                setOnClickListener { startActivity(Intent(this@StorageActivity, HistoryActivity::class.java)) }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        libraryCard.addView(libButtons)
        content.addView(libraryCard, topParams(10))

        // Download folder
        content.addView(sectionTitle("Download folder"), topParams(22))
        val folderCard = card()
        val folderTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        folderTop.addView(
            iconView(R.drawable.ic_folder, 19, palette.accent).apply {
                background = roundedDrawable(palette.panelAlt, 12)
                setPadding(dp(9), dp(9), dp(9), dp(9))
                layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
            },
        )
        val folderColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
            addView(uiLabel("Saving to", 11.5f, palette.muted))
            folderValue = uiLabel("", 14.5f, palette.text, bold = true).apply {
                setPadding(0, dp(2), 0, 0)
                maxLines = 2
            }
            addView(folderValue)
        }
        folderTop.addView(folderColumn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        folderMode = uiLabel("", 10.5f, palette.accent, bold = true)
        folderTop.addView(folderMode)
        folderCard.addView(folderTop)
        folderCaption = uiLabel("", 11.5f, palette.muted).apply {
            setPadding(0, dp(10), 0, 0)
        }
        folderCard.addView(folderCaption)
        val folderButtons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }
        folderButtons.addView(
            uiButton("Change folder", palette, primary = false).apply {
                textSize = 13f
                minHeight = dp(42)
                minimumHeight = dp(42)
                setOnClickListener { showFolderDialog() }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) },
        )
        folderButtons.addView(
            uiButton("Open folder", palette, primary = true).apply {
                textSize = 13f
                minHeight = dp(42)
                minimumHeight = dp(42)
                setOnClickListener { StorageTools.openDownloadFolder(this@StorageActivity) }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        folderCard.addView(folderButtons)
        content.addView(folderCard, topParams(10))

        // Temporary files
        content.addView(sectionTitle("Temporary files"), topParams(22))
        val tempCard = card()
        val tempTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tempTop.addView(
            iconView(R.drawable.ic_refresh, 19, palette.accent).apply {
                background = roundedDrawable(palette.panelAlt, 12)
                setPadding(dp(9), dp(9), dp(9), dp(9))
                layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
            },
        )
        val tempColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
            addView(uiLabel("Cache & leftover parts", 14.5f, palette.text, bold = true))
            addView(
                uiLabel("Thumbnails, yt-dlp caches and unfinished tasks", 11.5f, palette.muted).apply {
                    setPadding(0, dp(3), 0, 0)
                },
            )
        }
        tempTop.addView(tempColumn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        tempValue = uiLabel("—", 15f, palette.accent, bold = true)
        tempTop.addView(tempValue)
        tempCard.addView(tempTop)
        val clearBtn = uiButton("Clear temporary files", palette, primary = false).apply {
            textSize = 13f
            minHeight = dp(42)
            minimumHeight = dp(42)
            setOnClickListener { confirmClearTemporary() }
        }
        tempCard.addView(
            clearBtn,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            },
        )
        content.addView(tempCard, topParams(10))

        content.addView(
            uiLabel(
                "Clearing temporary files never deletes saved videos or active downloads. " +
                    "Your library stays on this device until you delete it.",
                11f,
                palette.muted,
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(6), dp(18), dp(6), 0)
            },
        )

        scroll.addView(content, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    private fun topParams(topDp: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(topDp) }

    private fun sectionTitle(text: String): TextView =
        uiLabel(text, 13f, palette.muted, bold = true).apply {
            letterSpacing = 0.08f
            setPadding(dp(4), 0, 0, 0)
        }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedDrawable(palette.panel, 20, palette.line)
        setPadding(dp(14), dp(14), dp(14), dp(14))
    }

    private fun statCell(caption: String, assign: (TextView) -> Unit): LinearLayout {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedDrawable(palette.panel, 18, palette.line)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val value = uiLabel("—", 19f, palette.text, bold = true)
        assign(value)
        tile.addView(value)
        tile.addView(
            uiLabel(caption, 11f, palette.muted).apply { setPadding(0, dp(4), 0, 0) },
        )
        return tile
    }

    private fun rowWithIcon(iconRes: Int, title: String, subtitle: String, value: TextView): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(
            iconView(iconRes, 19, palette.accent).apply {
                background = roundedDrawable(palette.panelAlt, 12)
                setPadding(dp(9), dp(9), dp(9), dp(9))
                layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
            },
        )
        value.textSize = 11.5f
        value.setTextColor(palette.muted)
        value.setPadding(0, dp(3), 0, 0)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
            addView(uiLabel(title, 14.5f, palette.text, bold = true))
            addView(
                uiLabel(subtitle, 11.5f, palette.muted).apply {
                    setPadding(0, dp(3), 0, 0)
                },
            )
            addView(value)
        }
        row.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return row
    }

    private fun refresh() {
        val device = StorageTools.deviceStorage(this)
        val tasks = DownloadManager.snapshot()
        val completed = tasks.filter { it.status == DownloadStatus.COMPLETED }
        val libraryBytes = completed.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        val tempBytes = StorageTools.tempBytes(this)

        freeValue.text = MediaPublisher.formatBytes(device.freeBytes)
        freeCaption.text = "free of ${MediaPublisher.formatBytes(device.totalBytes)} total"
        deviceBar.progress = if (device.totalBytes > 0L) {
            ((device.usedBytes * 100L) / device.totalBytes).toInt().coerceIn(0, 100)
        } else {
            0
        }
        libraryValue.text = completed.size.toString()
        librarySummary.text = "${completed.size} item${if (completed.size == 1) "" else "s"} · " +
            "${MediaPublisher.formatBytes(libraryBytes)} saved"
        tempValue.text = MediaPublisher.formatBytes(tempBytes)
        folderValue.text = MediaPublisher.saveLocationLabel(this)
        val custom = MediaPublisher.hasCustomSaveFolder(this)
        folderMode.text = if (custom) "CUSTOM" else "DEFAULT"
        folderCaption.text = if (custom) {
            "Chosen by you. If this folder becomes unavailable, VIDZORA falls back to Downloads/VIDZORA."
        } else {
            "The default folder. Pick any folder with Android's picker to change it."
        }
    }

    private fun showFolderDialog() {
        val custom = MediaPublisher.hasCustomSaveFolder(this)
        val builder = AlertDialog.Builder(this)
            .setTitle("Download folder")
            .setMessage(
                "Current folder: ${MediaPublisher.saveLocationLabel(this)}\n\n" +
                    "Pick any folder with Android's folder picker. If it becomes unavailable, VIDZORA falls back to Downloads/VIDZORA.",
            )
            .setPositiveButton("Choose folder") { _, _ -> openFolderPicker() }
            .setNegativeButton("Cancel", null)
        if (custom) {
            builder.setNeutralButton("Use default") { _, _ ->
                MediaPublisher.clearCustomSaveFolder(this)
                refresh()
                Toast.makeText(this, "Downloads will save to Downloads/VIDZORA", Toast.LENGTH_SHORT).show()
            }
        }
        builder.show()
    }

    private fun openFolderPicker() {
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                        Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION,
                )
            }
            startActivityForResult(intent, REQ_SAVE_TREE)
        } catch (_: Exception) {
            Toast.makeText(this, "This device doesn't have a folder picker", Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_SAVE_TREE && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            val name = MediaPublisher.setCustomSaveFolder(this, uri)
            if (name != null) {
                refresh()
                Toast.makeText(this, "New downloads will save to $name", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Couldn't use that folder. Try another one.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun confirmClearTemporary() {
        val bytes = StorageTools.tempBytes(this)
        if (bytes <= 0L) {
            Toast.makeText(this, "No temporary files to clear", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Clear temporary files")
            .setMessage("Free ${MediaPublisher.formatBytes(bytes)}? Saved videos and active downloads are kept.")
            .setPositiveButton("Clear") { _, _ ->
                Thread {
                    val freed = StorageTools.clearTemporary(applicationContext)
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        refresh()
                        Toast.makeText(
                            this,
                            if (freed > 0L) "Freed ${MediaPublisher.formatBytes(freed)}" else "Temporary files cleared",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }.start()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private companion object {
        const val REQ_SAVE_TREE = 5301
    }
}

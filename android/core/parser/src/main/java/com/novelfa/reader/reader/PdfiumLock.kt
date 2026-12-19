package com.novelfa.reader.reader

/** Shared monitor serializing all PDFium native calls (render + text bridge are not thread-safe). Moved to core:parser in Phase 3 (cover backfill in core:data synchronizes on it). */
object PdfiumLock

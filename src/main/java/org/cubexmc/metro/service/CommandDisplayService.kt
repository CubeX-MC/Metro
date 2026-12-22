package org.cubexmc.metro.service

/**
 * Shared display helpers for command views.
 */
class CommandDisplayService {
    class Page<T>(
        private val items: List<T>,
        private val page: Int,
        private val totalPages: Int,
        private val totalItems: Int,
        private val pageSize: Int,
    ) {
        fun items(): List<T> = items
        fun page(): Int = page
        fun totalPages(): Int = totalPages
        fun totalItems(): Int = totalItems
        fun pageSize(): Int = pageSize
    }

    fun <T> paginate(items: List<T>?, requestedPage: Int?): Page<T> = paginate(items, requestedPage, DEFAULT_PAGE_SIZE)

    fun <T> paginate(items: List<T>?, requestedPage: Int?, pageSize: Int): Page<T> {
        if (pageSize <= 0) {
            throw IllegalArgumentException("pageSize must be greater than zero")
        }

        val safeItems = items ?: emptyList()
        val totalItems = safeItems.size
        val totalPages = maxOf(1, kotlin.math.ceil(totalItems / pageSize.toDouble()).toInt())
        var page = requestedPage ?: 1
        if (page < 1) {
            page = 1
        } else if (page > totalPages) {
            page = totalPages
        }

        val start = (page - 1) * pageSize
        val end = minOf(start + pageSize, totalItems)
        val pageItems = if (totalItems == 0) emptyList() else java.util.List.copyOf(safeItems.subList(start, end))
        return Page(pageItems, page, totalPages, totalItems, pageSize)
    }

    fun pageHeader(header: String, page: Page<*>): String = header + " §e(" + page.page() + "/" + page.totalPages() + ")"

    companion object {
        const val DEFAULT_PAGE_SIZE: Int = 8
    }
}

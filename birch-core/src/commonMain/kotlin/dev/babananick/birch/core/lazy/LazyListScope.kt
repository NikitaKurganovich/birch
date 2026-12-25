package dev.babananick.birch.core.lazy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import dev.babananick.birch.core.BirchComposable

/** Receiver scope for item composables inside [LazyColumn] and [LazyRow]. */
@Stable
public interface LazyItemScope

internal object LazyItemScopeImpl : LazyItemScope

/** DSL scope used to declare lazy list items via [item] and [items]. */
public interface LazyListScope {
    /** Adds a single item to the list. */
    public fun item(
        key: Any? = null,
        contentType: Any? = null,
        content: @Composable @BirchComposable LazyItemScope.() -> Unit,
    )

    /** Adds [count] items to the list. */
    public fun items(
        count: Int,
        key: ((index: Int) -> Any)? = null,
        contentType: (index: Int) -> Any? = { null },
        itemContent: @Composable @BirchComposable LazyItemScope.(index: Int) -> Unit,
    )
}

/** Adds a [List] of items to the list. */
public inline fun <T> LazyListScope.items(
    items: List<T>,
    noinline key: ((item: T) -> Any)? = null,
    crossinline contentType: (item: T) -> Any? = { null },
    crossinline itemContent: @Composable @BirchComposable LazyItemScope.(item: T) -> Unit,
) {
    items(
        count = items.size,
        key = if (key != null) { index: Int -> key(items[index]) } else null,
        contentType = { index: Int -> contentType(items[index]) },
    ) { index ->
        itemContent(items[index])
    }
}

/** Adds an indexed [List] of items to the list. */
public inline fun <T> LazyListScope.itemsIndexed(
    items: List<T>,
    noinline key: ((index: Int, item: T) -> Any)? = null,
    crossinline contentType: (index: Int, item: T) -> Any? = { _, _ -> null },
    crossinline itemContent: @Composable @BirchComposable LazyItemScope.(index: Int, item: T) -> Unit,
) {
    items(
        count = items.size,
        key = if (key != null) { index: Int -> key(index, items[index]) } else null,
        contentType = { index: Int -> contentType(index, items[index]) },
    ) { index ->
        itemContent(index, items[index])
    }
}

/** Adds an [Array] of items to the list. */
public inline fun <T> LazyListScope.items(
    items: Array<T>,
    noinline key: ((item: T) -> Any)? = null,
    crossinline contentType: (item: T) -> Any? = { null },
    crossinline itemContent: @Composable @BirchComposable LazyItemScope.(item: T) -> Unit,
) {
    items(
        count = items.size,
        key = if (key != null) { index: Int -> key(items[index]) } else null,
        contentType = { index: Int -> contentType(items[index]) },
    ) { index ->
        itemContent(items[index])
    }
}

/** Adds an indexed [Array] of items to the list. */
public inline fun <T> LazyListScope.itemsIndexed(
    items: Array<T>,
    noinline key: ((index: Int, item: T) -> Any)? = null,
    crossinline contentType: (index: Int, item: T) -> Any? = { _, _ -> null },
    crossinline itemContent: @Composable @BirchComposable LazyItemScope.(index: Int, item: T) -> Unit,
) {
    items(
        count = items.size,
        key = if (key != null) { index: Int -> key(index, items[index]) } else null,
        contentType = { index: Int -> contentType(index, items[index]) },
    ) { index ->
        itemContent(index, items[index])
    }
}

/** Default structural key assigned when a caller omits an explicit `key` lambda. */
public data class DefaultLazyKey(public val index: Int)

/**
 * Interval-indexed provider of item keys, content types, and item composables.
 * Renderers use this to populate only the visible window (plus overscan) without
 * composing off-screen items.
 */
@Stable
public interface LazyItemProvider {
    public val itemCount: Int
    public fun key(index: Int): Any
    public fun contentType(index: Int): Any?

    @Composable
    @BirchComposable
    public fun ItemContent(index: Int)

    /** Returns the index matching [key], or `-1` if not found. */
    public fun indexOfKey(key: Any): Int

    public companion object {
        public val Empty: LazyItemProvider = EmptyLazyItemProvider
    }
}

/**
 * Optional batch reverse lookup for a [LazyItemProvider]. Providers that can resolve
 * several keys more efficiently than calling [LazyItemProvider.indexOfKey] per key
 * (or than the viewport's default single scan of `key(index)`) implement this
 * interface; the viewport calls [indexOfKeys] once per dataset remap.
 */
public interface LazyItemKeyLookup {
    /**
     * Resolves [keys] to their first matching indices. Keys that are not present must be
     * omitted from the returned map; indices are validated by the caller.
     */
    public fun indexOfKeys(keys: Collection<Any>): Map<Any, Int>
}

private object EmptyLazyItemProvider : LazyItemProvider {
    override val itemCount: Int = 0
    override fun key(index: Int): Any = throw IndexOutOfBoundsException("Empty LazyItemProvider has no index $index")
    override fun contentType(index: Int): Any? = null

    @Composable
    @BirchComposable
    override fun ItemContent(index: Int) = Unit

    override fun indexOfKey(key: Any): Int = -1
}

internal class LazyInterval(
    val startIndex: Int,
    val size: Int,
    val key: ((localIndex: Int) -> Any)?,
    val contentType: (localIndex: Int) -> Any?,
    val content: @Composable @BirchComposable LazyItemScope.(localIndex: Int) -> Unit,
)

internal class LazyListScopeImpl : LazyListScope {
    private val intervals = mutableListOf<LazyInterval>()
    private var totalSize = 0

    override fun item(
        key: Any?,
        contentType: Any?,
        content: @Composable @BirchComposable LazyItemScope.() -> Unit,
    ) {
        intervals += LazyInterval(
            startIndex = totalSize,
            size = 1,
            key = if (key != null) { _ -> key } else null,
            contentType = { contentType },
            content = { _ -> content() },
        )
        totalSize += 1
    }

    override fun items(
        count: Int,
        key: ((index: Int) -> Any)?,
        contentType: (index: Int) -> Any?,
        itemContent: @Composable @BirchComposable LazyItemScope.(index: Int) -> Unit,
    ) {
        require(count >= 0) { "LazyListScope.items count must be >= 0, was $count" }
        if (count == 0) return
        intervals += LazyInterval(
            startIndex = totalSize,
            size = count,
            key = key,
            contentType = contentType,
            content = itemContent,
        )
        totalSize += count
    }

    fun build(): LazyItemProvider =
        if (totalSize == 0) LazyItemProvider.Empty else LazyIntervalContent(intervals.toList(), totalSize)
}

internal class LazyIntervalContent(
    private val intervals: List<LazyInterval>,
    override val itemCount: Int,
) : LazyItemProvider, LazyItemKeyLookup {

    private fun intervalFor(index: Int): LazyInterval {
        if (index !in 0 until itemCount) {
            throw IndexOutOfBoundsException("Index $index out of bounds for itemCount $itemCount")
        }
        var lo = 0
        var hi = intervals.lastIndex
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val interval = intervals[mid]
            when {
                index < interval.startIndex -> hi = mid - 1
                index >= interval.startIndex + interval.size -> lo = mid + 1
                else -> return interval
            }
        }
        error("Inconsistent interval table for index $index / $itemCount")
    }

    override fun key(index: Int): Any {
        val interval = intervalFor(index)
        val local = index - interval.startIndex
        return interval.key?.invoke(local) ?: DefaultLazyKey(index)
    }

    override fun contentType(index: Int): Any? {
        val interval = intervalFor(index)
        return interval.contentType(index - interval.startIndex)
    }

    @Composable
    @BirchComposable
    override fun ItemContent(index: Int) {
        val interval = intervalFor(index)
        val local = index - interval.startIndex
        LazyItemScopeImpl.apply {
            interval.content(this, local)
        }
    }

    override fun indexOfKey(key: Any): Int {
        if (itemCount == 0) return -1
        if (key is DefaultLazyKey && key.index in 0 until itemCount) {
            val interval = intervalFor(key.index)
            if (interval.key == null) return key.index
        }
        for (interval in intervals) {
            val keyProvider = interval.key ?: continue
            for (local in 0 until interval.size) {
                if (keyProvider(local) == key) {
                    return interval.startIndex + local
                }
            }
        }
        return -1
    }

    override fun indexOfKeys(keys: Collection<Any>): Map<Any, Int> {
        if (keys.isEmpty() || itemCount == 0) return emptyMap()
        val resolved = HashMap<Any, Int>()
        val pending = HashSet<Any>()
        for (key in keys) {
            if (key in resolved || key in pending) continue
            if (key is DefaultLazyKey && key.index in 0 until itemCount) {
                val interval = intervalFor(key.index)
                if (interval.key == null) {
                    resolved[key] = key.index
                    continue
                }
            }
            pending += key
        }
        if (pending.isEmpty()) return resolved
        for (interval in intervals) {
            val keyProvider = interval.key ?: continue
            for (local in 0 until interval.size) {
                val candidate = keyProvider(local)
                if (pending.remove(candidate)) {
                    resolved[candidate] = interval.startIndex + local
                    if (pending.isEmpty()) return resolved
                }
            }
        }
        return resolved
    }
}

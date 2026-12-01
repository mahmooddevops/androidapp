package com.rideassist.core

/**
 * A platform-neutral snapshot of one on-screen view. The Android service builds this tree from
 * AccessibilityNodeInfo; tests and the DumpCheck tool build it from uiautomator XML dumps. That
 * way the exact same adapter code runs on a phone and on a laptop.
 */
class UiNode(
    val text: String? = null,
    val contentDescription: String? = null,
    val viewId: String? = null,
    val className: String? = null,
    val isClickable: Boolean = false,
    val bounds: String? = null,
    private val onClick: (() -> Boolean)? = null,
) {
    private val _children = mutableListOf<UiNode>()
    val children: List<UiNode> get() = _children

    var parent: UiNode? = null
        private set

    fun add(child: UiNode): UiNode {
        child.parent = this
        _children.add(child)
        return child
    }

    /** Clicks this node, or its nearest clickable ancestor (text labels are rarely the clickable view). */
    fun click(): Boolean {
        var n: UiNode? = this
        while (n != null) {
            if (n.isClickable) return n.onClick?.invoke() ?: false
            n = n.parent
        }
        return false
    }

    fun walk(): Sequence<UiNode> = sequence {
        yield(this@UiNode)
        for (c in _children) yieldAll(c.walk())
    }

    fun ancestors(): Sequence<UiNode> = generateSequence(parent) { it.parent }

    /** Non-blank text and content description of this node only. */
    fun ownLabels(): List<String> =
        listOfNotNull(text, contentDescription).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
}

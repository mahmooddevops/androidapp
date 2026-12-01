package com.rideassist.core

import java.io.StringReader
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.xml.sax.InputSource

/** Turns `adb shell uiautomator dump` XML into a [UiNode] tree so adapters can run off-device. */
object UiAutomatorXml {

    fun parse(xml: String, onClick: ((UiNode) -> Boolean)? = null): UiNode {
        val factory = DocumentBuilderFactory.newInstance().apply {
            // Dumps come from a phone, but treat them as untrusted anyway.
            setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            isXIncludeAware = false
            isExpandEntityReferences = false
        }
        val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
        val rootEl = doc.documentElement
        val top = UiNode(className = "hierarchy")
        for (i in 0 until rootEl.childNodes.length) {
            (rootEl.childNodes.item(i) as? Element)?.let { top.add(convert(it, onClick)) }
        }
        return top
    }

    private fun convert(el: Element, onClick: ((UiNode) -> Boolean)?): UiNode {
        lateinit var self: UiNode
        self = UiNode(
            text = el.getAttribute("text").ifEmpty { null },
            contentDescription = el.getAttribute("content-desc").ifEmpty { null },
            viewId = el.getAttribute("resource-id").ifEmpty { null },
            className = el.getAttribute("class").ifEmpty { null },
            isClickable = el.getAttribute("clickable") == "true",
            bounds = el.getAttribute("bounds").ifEmpty { null },
            onClick = onClick?.let { cb -> { cb(self) } },
        )
        for (i in 0 until el.childNodes.length) {
            (el.childNodes.item(i) as? Element)?.takeIf { it.tagName == "node" }
                ?.let { self.add(convert(it, onClick)) }
        }
        return self
    }

    /** How many nodes carry any text or description. A near-zero count means the app hides its screen. */
    fun labelledNodeCount(root: UiNode): Int = root.walk().count { it.ownLabels().isNotEmpty() }
}

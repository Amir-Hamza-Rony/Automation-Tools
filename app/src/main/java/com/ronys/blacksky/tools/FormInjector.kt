package com.ronys.blacksky.tools

object FormInjector {

    fun buildAutofillScript(varName: String, value: String?): String {
        if (value == null) return "void 0;"
        val safeName = escapeJs(varName)
        val safeValue = escapeJs(value)
        return "try{" +
            "var el = document.getElementById('" + safeName + "') || document.querySelector('input[name=\"' + safeName + '\"]');" +
            "if(el){el.value='" + safeValue + "';}" +
            "}catch(e){}void 0;"
    }

    private fun escapeJs(s: String): String {
        val sb = StringBuilder()
        for (c in s) {
            when (c) {
                '\\' -> sb.append("\\\\")
                '\'' -> sb.append("\\'")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }
}

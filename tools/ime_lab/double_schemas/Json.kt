package org.json

object JSONObject { fun quote(text: String) = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"" }

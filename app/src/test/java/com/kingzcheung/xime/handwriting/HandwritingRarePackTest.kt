package com.kingzcheung.xime.handwriting

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HandwritingRarePackTest {

    private fun fakeCopy(modelSha: String, compatible: List<String> = emptyList()): (String) -> ByteArray = { name ->
        when (name) {
            HandwritingRarePack.META -> {
                val obj = JSONObject()
                    .put("model_sha256", modelSha)
                    .put("n", 1)
                    .put("count", 1)
                    .put("labels", "栞")
                if (compatible.isNotEmpty()) {
                    val arr = JSONArray()
                    compatible.forEach(arr::put)
                    obj.put("compatible_model_sha256", arr)
                }
                obj.toString().toByteArray(Charsets.UTF_8)
            }
            else -> ByteArray(5)
        }
    }

    @Test fun detectsStaleTemplateAfterHandwritingModelAutoUpgrade() {
        val v12Sha = "8a6095f9ccd222fa391d4e98e2795f478d3d88daaa62d4844677fac18c7acb02"
        val v13Sha = "e0250abf61e7efdf9ae0e4abd64ef7d52d86fc412d9f11a7c2615cdd4fca6d2b"

        // Empty copies -> missing
        assertTrue(HandwritingRarePack.isTemplateMismatch(emptyList(), v13Sha))

        // Downloaded v1.2 template still on disk after ochwpro upgraded to v1.3 -> MUST report mismatch
        assertTrue(HandwritingRarePack.isTemplateMismatch(listOf(fakeCopy(v12Sha)), v13Sha))

        // Once v1.3 template is downloaded ahead of bundled v1.2 -> satisfied
        assertFalse(HandwritingRarePack.isTemplateMismatch(listOf(fakeCopy(v13Sha), fakeCopy(v12Sha)), v13Sha))

        // Personal fine-tuned model without catalog SHA -> do not reject existing template
        assertFalse(HandwritingRarePack.isTemplateMismatch(listOf(fakeCopy(v12Sha)), null))
    }
}

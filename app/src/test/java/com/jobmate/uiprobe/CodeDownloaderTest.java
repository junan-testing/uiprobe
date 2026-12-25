package com.jobmate.uiprobe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class CodeDownloaderTest {
    @Test
    public void zipKeepsPythonExtensionsAndFolderLayout() throws Exception {
        Map<String, String> files = new LinkedHashMap<>();
        files.put("pages/login_flow_page.py", "class LoginFlowPage:\n    pass\n");
        files.put("testcases/test_login_flow.py", "def test_login():\n    pass\n");
        files.put("README.md", "# 文件夹导出说明\n");

        byte[] zipped = CodeDownloader.buildZip(files);
        assertNotNull(zipped);

        Map<String, String> contents = new LinkedHashMap<>();
        try (ZipInputStream zip = new ZipInputStream(
                new ByteArrayInputStream(zipped), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            byte[] buffer = new byte[1024];
            while ((entry = zip.getNextEntry()) != null) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                int read;
                while ((read = zip.read(buffer)) > 0) {
                    out.write(buffer, 0, read);
                }
                contents.put(entry.getName(), out.toString("UTF-8"));
            }
        }

        assertEquals(3, contents.size());
        assertTrue(contents.containsKey("pages/login_flow_page.py"));
        assertTrue(contents.containsKey("testcases/test_login_flow.py"));
        assertTrue(contents.containsKey("README.md"));
        assertTrue(contents.get("pages/login_flow_page.py").contains("class LoginFlowPage"));
        assertTrue(contents.get("README.md").contains("# 文件夹导出说明"));
    }

    @Test
    public void mimeTypesMatchExportExtensions() {
        assertEquals("text/x-python", CodeDownloader.mimeTypeFor("login_flow_page.py"));
        assertEquals("text/markdown", CodeDownloader.mimeTypeFor("README.md"));
        assertEquals("application/zip", CodeDownloader.mimeTypeFor("login_module.zip"));
        assertEquals("application/json", CodeDownloader.mimeTypeFor("flow.json"));
        assertEquals("application/octet-stream", CodeDownloader.mimeTypeFor("data.bin"));
    }
}

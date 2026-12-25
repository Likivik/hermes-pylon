package com.m57.hermescontrol.data.remote

import com.m57.hermescontrol.data.remote.generated.CreateManagedDirectoryApiFilesMkdirPostResponse
import com.m57.hermescontrol.data.remote.generated.DeleteManagedFileApiFilesDeleteResponse
import com.m57.hermescontrol.data.remote.generated.ListManagedFilesApiFilesGetResponse
import com.m57.hermescontrol.data.remote.generated.ReadManagedFileApiFilesReadGetResponse
import com.m57.hermescontrol.data.remote.generated.UploadManagedFileApiFilesUploadPostResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class FilesWireMappingTest {
    @Test
    fun list_wire_response_maps_to_domain() {
        val wire =
            HermesJson.instance.decodeFromString(
                ListManagedFilesApiFilesGetResponse.serializer(),
                """
                {
                  "path": "/opt/data/seed",
                  "parent": "/opt/data",
                  "entries": [
                    {"name": "notes.md", "path": "/opt/data/seed/notes.md",
                     "is_directory": false, "size": 1040, "mtime": 0.5, "mime_type": "text/markdown"}
                  ],
                  "root": "/opt/data",
                  "locked_root": "/opt/data",
                  "can_change_path": false
                }
                """.trimIndent(),
            )

        val domain = wire.toDomain()

        assertEquals("/opt/data/seed", domain.path)
        assertEquals("/opt/data", domain.parent)
        assertEquals("/opt/data", domain.lockedRoot)
        assertEquals(1, domain.entries.size)
        val entry = domain.entries.single()
        assertEquals("notes.md", entry.name)
        assertEquals(1040L, entry.size)
        assertEquals(0.5, entry.mtime)
        assertEquals("text/markdown", entry.mimeType)
    }

    @Test
    fun read_wire_response_maps_to_domain() {
        val wire =
            HermesJson.instance.decodeFromString(
                ReadManagedFileApiFilesReadGetResponse.serializer(),
                """
                {"name":"notes.md","path":"/opt/data/seed/notes.md","size":1040,
                 "mime_type":"text/markdown","data_url":"data:text/markdown;base64,aGk=",
                 "root":"/opt/data","locked_root":"/opt/data","can_change_path":true}
                """.trimIndent(),
            )

        val domain = wire.toDomain()

        assertEquals("notes.md", domain.name)
        assertEquals(1040L, domain.size)
        assertEquals("text/markdown", domain.mimeType)
        assertEquals("data:text/markdown;base64,aGk=", domain.dataUrl)
        assertTrue(domain.canChangePath)
    }

    @Test
    fun upload_wire_response_maps_to_domain() {
        val wire =
            HermesJson.instance.decodeFromString(
                UploadManagedFileApiFilesUploadPostResponse.serializer(),
                """
                {"ok":true,"path":"/opt/data/seed/r1-upload.txt",
                 "entry":{"name":"r1-upload.txt","path":"/opt/data/seed/r1-upload.txt",
                          "is_directory":false,"size":2,"mtime":0.0,"mime_type":"text/plain"},
                 "root":"/opt/data","locked_root":"/opt/data","can_change_path":false}
                """.trimIndent(),
            )

        val domain = wire.toDomain()

        assertTrue(domain.ok)
        assertEquals("/opt/data/seed/r1-upload.txt", domain.path)
        val entry = assertNotNull(domain.entry)
        assertEquals("r1-upload.txt", entry.name)
        assertEquals(2L, entry.size)
    }

    @Test
    fun delete_wire_response_maps_to_domain() {
        val wire =
            HermesJson.instance.decodeFromString(
                DeleteManagedFileApiFilesDeleteResponse.serializer(),
                """{"ok":true,"path":"/opt/data/seed/r1-delete.txt","root":"/opt/data"}""",
            )

        val domain = wire.toDomain()

        assertTrue(domain.ok)
        assertEquals("/opt/data/seed/r1-delete.txt", domain.path)
        assertEquals("/opt/data", domain.root)
    }

    @Test
    fun mkdir_wire_response_maps_nullable_entry_fields() {
        val wire =
            HermesJson.instance.decodeFromString(
                CreateManagedDirectoryApiFilesMkdirPostResponse.serializer(),
                """
                {"ok":true,"path":"/opt/data/seed/r1-dir",
                 "entry":{"name":"r1-dir","path":"/opt/data/seed/r1-dir","is_directory":true,
                          "size":null,"mtime":0.0,"mime_type":null}}
                """.trimIndent(),
            )

        val domain = wire.toDomain()

        val entry = assertNotNull(domain.entry)
        assertTrue(entry.isDirectory)
        assertEquals(null, entry.size)
        assertEquals(null, entry.mimeType)
    }
}

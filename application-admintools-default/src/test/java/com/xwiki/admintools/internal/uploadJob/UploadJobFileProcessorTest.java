/*
 * See the NOTICE file distributed with this work for additional
 * information regarding copyright ownership.
 *
 * This is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation; either version 2.1 of
 * the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this software; if not, write to the Free
 * Software Foundation, Inc., 51 Franklin St, Fifth Floor, Boston, MA
 * 02110-1301 USA, or see the FSF site: http://www.fsf.org.
 */
package com.xwiki.admintools.internal.uploadJob;

import java.io.BufferedWriter;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import javax.inject.Named;
import javax.inject.Provider;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.xwiki.environment.Environment;
import org.xwiki.model.reference.AttachmentReference;
import org.xwiki.model.reference.AttachmentReferenceResolver;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.test.annotation.BeforeComponent;
import org.xwiki.test.junit5.XWikiTempDir;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.XWiki;
import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.XWikiException;
import com.xpn.xwiki.doc.XWikiAttachment;
import com.xpn.xwiki.doc.XWikiDocument;
import com.xwiki.admintools.ServerInfo;
import com.xwiki.admintools.internal.data.identifiers.CurrentServer;
import com.xwiki.admintools.jobs.PackageUploadJobRequest;
import com.xwiki.admintools.jobs.PackageUploadJobStatus;
import com.xwiki.admintools.uploadPackageJob.UploadPackageJobResource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit test for {@link UploadJobFileProcessor}.
 */
@ComponentTest
class UploadJobFileProcessorTest
{
    private final String SERVER_PATH = "path/to/xwiki/install";

    @InjectMockComponents
    private UploadJobFileProcessor fileProcessor;

    @MockComponent
    private Provider<XWikiContext> wikiContextProvider;

    @MockComponent
    private XWikiContext wikiContext;

    @MockComponent
    @Named("current")
    private AttachmentReferenceResolver<String> attachmentReferenceResolver;

    @MockComponent
    private AttachmentReference attachmentReference;

    @Mock
    private XWikiDocument wikiDocument;

    @Mock
    private XWiki wiki;

    @Mock
    private XWikiAttachment wikiAttachment;

    private final DocumentReference packagesStoreReference =
        new DocumentReference("xwiki", List.of("AdminTools", "Code"), "PackagesStore");

    @XWikiTempDir
    private File tmpDir;

    private File permDir;

    private File testFile;

    private File jarTestFile;

    private File jarTestFile2;

    private File archDir;

    private File jarArchDir;

    private File jarArchDirDuplicates;

    private File targetDir;

    private File targetFile;

    private File jarTargetFile;

    private File jarTargetFile1;

    private File jarTargetFile2;

    private File zipFile;

    private File jarZipFile;

    private File jarZipFile2;

    private ZipInputStream inputStream;

    private ZipInputStream jarInputStream;

    private ZipInputStream jarInputStream2;

    private ZipEntry zipEntry;

    private ZipEntry jarZipEntry;

    private ZipEntry jarZipEntry2;

    private PackageUploadJobStatus status;

    @Mock
    private UploadPackageJobResource resource;

    @MockComponent
    private CurrentServer currentServer;

    @MockComponent
    private ServerInfo serverInfo;

    @MockComponent
    private Environment environment;

    @BeforeComponent
    void setUp() throws IOException
    {
        tmpDir.mkdir();
        tmpDir.deleteOnExit();

        targetDir = new File(tmpDir, "target_folder");
        archDir = new File(tmpDir, "resource_folder");
        jarArchDir = new File(tmpDir, "jar_target_folder");
        jarArchDirDuplicates = new File(tmpDir, "jar_target_folder2");
        permDir = new File(tmpDir, "permanent_directory");

        targetDir.mkdir();
        archDir.mkdir();
        jarArchDir.mkdir();
        jarArchDirDuplicates.mkdir();
        permDir.mkdir();

        testFile = new File(archDir, "resource_file.txt");
        jarTestFile = new File(jarArchDir, "ant-launcher-1.10.11-client-development-special.jar");
        jarTestFile2 = new File(jarArchDirDuplicates, "bcutil-jdk18on-1.72-client-development-special.jar");
        zipFile = new File(tmpDir, "archive");
        jarZipFile = new File(tmpDir, "jar_archive");
        jarZipFile2 = new File(tmpDir, "jar_archive2");
        targetFile = new File(targetDir, "resource_file.txt");
        jarTargetFile = new File(targetDir, "ant-launcher-1.10.11.jar");
        jarTargetFile1 = new File(targetDir, "bcutil-jdk18on-1.72.jar");
        jarTargetFile2 = new File(targetDir, "bcutil-jdk18on-1.72-something.jar");

        testFile.createNewFile();
        jarTestFile.createNewFile();
        jarTestFile2.createNewFile();
        zipFile.createNewFile();
        jarZipFile.createNewFile();
        targetFile.createNewFile();
        jarTargetFile.createNewFile();
        jarTargetFile1.createNewFile();
        jarTargetFile2.createNewFile();

        BufferedWriter writer = new BufferedWriter(new FileWriter(testFile.getAbsolutePath()));
        writer.append("test content");
        writer.close();

        zipFile(archDir, zipFile);
        inputStream = new ZipInputStream(new FileInputStream(zipFile.getAbsolutePath()));
        zipEntry = inputStream.getNextEntry();

        zipFile(jarArchDir, jarZipFile);
        jarInputStream = new ZipInputStream(new FileInputStream(jarZipFile.getAbsolutePath()));
        jarZipEntry = jarInputStream.getNextEntry();

        zipFile(jarArchDirDuplicates, jarZipFile2);
        jarInputStream2 = new ZipInputStream(new FileInputStream(jarZipFile2.getAbsolutePath()));
        jarZipEntry2 = jarInputStream2.getNextEntry();

        when(currentServer.getCurrentServer()).thenReturn(serverInfo);
        when(serverInfo.getXWikiInstallFolderPath()).thenReturn(targetDir.getPath());
        when(environment.getPermanentDirectory()).thenReturn(new File(tmpDir, "permanent_directory"));
    }

    @BeforeEach
    void beforeEach()
    {
        status = new PackageUploadJobStatus("admintools.uploadpackage", new PackageUploadJobRequest(), null, null);
    }

    @Test
    @Order(1)
    void initializeBackupFolder() throws IOException
    {
        fileProcessor.initializeBackupFolder(status.getJobID());
        assertTrue(environment.getPermanentDirectory().toPath().resolve("adminTools").resolve("backup")
            .resolve(String.join("_", status.getJobID())).toFile().exists());
    }

    @Test
    @Order(1)
    void getArchiveInputStream() throws XWikiException, IOException
    {
        when(wikiContextProvider.get()).thenReturn(wikiContext);
        when(wikiContext.getWiki()).thenReturn(wiki);
        String fileRef = "fileRef";
        when(attachmentReferenceResolver.resolve(fileRef)).thenReturn(attachmentReference);
        when(attachmentReference.getDocumentReference()).thenReturn(packagesStoreReference);
        when(wiki.getDocument(packagesStoreReference, wikiContext)).thenReturn(wikiDocument);
        when(wikiDocument.getAttachment(null)).thenReturn(wikiAttachment);
        when(wikiAttachment.getContentInputStream(wikiContext)).thenReturn(
            new ByteArrayInputStream(fileRef.getBytes()));
        assertEquals(fileRef, new String(fileProcessor.getArchiveInputStream(fileRef).readAllBytes()));
    }

    @Test
    void getArchiveInputStreamMissingAttachment() throws XWikiException
    {
        when(wikiContextProvider.get()).thenReturn(wikiContext);
        when(wikiContext.getWiki()).thenReturn(wiki);
        when(attachmentReferenceResolver.resolve("fileRef")).thenReturn(attachmentReference);
        when(attachmentReference.getDocumentReference()).thenReturn(packagesStoreReference);
        when(wiki.getDocument(packagesStoreReference, wikiContext)).thenReturn(wikiDocument);

        IllegalArgumentException exception =
            assertThrows(IllegalArgumentException.class, () -> fileProcessor.getArchiveInputStream("fileRef"));
        assertEquals("The package attachment does not exist.", exception.getMessage());
    }

    @Test
    void getArchiveInputStreamOutsidePackagesStore() throws XWikiException
    {
        when(wikiContextProvider.get()).thenReturn(wikiContext);
        when(wikiContext.getWiki()).thenReturn(wiki);
        when(attachmentReferenceResolver.resolve("fileRef")).thenReturn(attachmentReference);
        when(attachmentReference.getDocumentReference())
            .thenReturn(new DocumentReference("xwiki", "Sandbox", "WebHome"));

        IllegalArgumentException exception =
            assertThrows(IllegalArgumentException.class, () -> fileProcessor.getArchiveInputStream("fileRef"));
        assertEquals("The package must be an attachment of [xwiki:AdminTools.Code.PackagesStore].",
            exception.getMessage());
        verify(wiki, never()).getDocument(any(DocumentReference.class), any(XWikiContext.class));
    }

    @Test
    void resolvePackageReference()
    {
        when(attachmentReferenceResolver.resolve("xwiki:AdminTools.Code.PackagesStore@package.zip"))
            .thenReturn(new AttachmentReference("package.zip", packagesStoreReference));
        assertEquals(new AttachmentReference("package.zip", packagesStoreReference),
            fileProcessor.resolvePackageReference("xwiki:AdminTools.Code.PackagesStore@package.zip"));
    }

    @Test
    void resolvePackageReferenceSubwiki()
    {
        // The store of the wiki the attachment belongs to is accepted, whatever the current wiki.
        DocumentReference subwikiStore = new DocumentReference("subwiki", List.of("AdminTools", "Code"), "PackagesStore");
        when(attachmentReferenceResolver.resolve("subwiki:AdminTools.Code.PackagesStore@package.zip"))
            .thenReturn(new AttachmentReference("package.zip", subwikiStore));

        assertEquals(new AttachmentReference("package.zip", subwikiStore),
            fileProcessor.resolvePackageReference("subwiki:AdminTools.Code.PackagesStore@package.zip"));
    }

    @Test
    void resolvePackageReferenceInvalid()
    {
        // Another page of the subwiki.
        when(attachmentReferenceResolver.resolve("subwiki:Sandbox.WebHome@package.zip")).thenReturn(
            new AttachmentReference("package.zip", new DocumentReference("subwiki", "Sandbox", "WebHome")));
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
            () -> fileProcessor.resolvePackageReference("subwiki:Sandbox.WebHome@package.zip"));
        assertEquals("The package must be an attachment of [subwiki:AdminTools.Code.PackagesStore].",
            exception.getMessage());

        // Same page name in another space.
        when(attachmentReferenceResolver.resolve("xwiki:Sandbox.PackagesStore@package.zip")).thenReturn(
            new AttachmentReference("package.zip", new DocumentReference("xwiki", "Sandbox", "PackagesStore")));
        assertThrows(IllegalArgumentException.class,
            () -> fileProcessor.resolvePackageReference("xwiki:Sandbox.PackagesStore@package.zip"));

        exception =
            assertThrows(IllegalArgumentException.class, () -> fileProcessor.resolvePackageReference(" "));
        assertEquals("No package attachment was given.", exception.getMessage());
        assertThrows(IllegalArgumentException.class, () -> fileProcessor.resolvePackageReference(null));
    }

    @Test
    void resolveTargetFile() throws IOException
    {
        File subFolder = new File(targetDir, "WEB-INF/lib");
        subFolder.mkdirs();
        File rootPath = targetDir.toPath().toRealPath().toFile();

        assertEquals(new File(rootPath, "WEB-INF/lib/library-1.0.jar"),
            fileProcessor.resolveTargetFile("WEB-INF/lib/library-1.0.jar"));
        assertEquals(new File(rootPath, "resource_file.txt"), fileProcessor.resolveTargetFile("resource_file.txt"));
    }

    @Test
    void resolveTargetFileInvalidEntries()
    {
        new File(targetDir, "folder").mkdir();
        List<String> invalidEntries = List.of("", " ", "/etc/passwd", new File(tmpDir, "outside.txt").getAbsolutePath(),
            "../outside.txt", "folder/../../outside.txt", "folder/../resource_file.txt", "./resource_file.txt",
            "folder//file.txt", "folder/", "folder", "C:/outside.txt", "folder\\..\\..\\outside.txt",
            "missing_folder/file.txt");
        for (String entry : invalidEntries) {
            IOException exception = assertThrows(IOException.class, () -> fileProcessor.resolveTargetFile(entry),
                () -> String.format("Entry [%s] should be refused.", entry));
            assertTrue(exception.getMessage().startsWith(String.format("The archive entry [%s]", entry)));
        }
        assertFalse(new File(tmpDir, "outside.txt").exists());
    }

    @Test
    void resolveTargetFileSymbolicLinks() throws IOException
    {
        File outsideFolder = new File(tmpDir, "outside_folder");
        outsideFolder.mkdir();
        File outsideFile = new File(outsideFolder, "outside.txt");
        outsideFile.createNewFile();
        Files.createSymbolicLink(new File(targetDir, "linked_folder").toPath(), outsideFolder.toPath());
        Files.createSymbolicLink(new File(targetDir, "linked_file.txt").toPath(), outsideFile.toPath());

        assertThrows(IOException.class, () -> fileProcessor.resolveTargetFile("linked_folder/file.txt"));
        assertThrows(IOException.class, () -> fileProcessor.resolveTargetFile("linked_file.txt"));
    }

    @Test
    void resolveTargetFileNoInstallFolder()
    {
        when(serverInfo.getXWikiInstallFolderPath()).thenReturn(null);
        IOException exception =
            assertThrows(IOException.class, () -> fileProcessor.resolveTargetFile("resource_file.txt"));
        assertEquals("The XWiki installation folder could not be found.", exception.getMessage());
    }

    @Test
    @Order(2)
    void processFileContent() throws IOException
    {
        when(resource.getTargetFile()).thenReturn(jarTargetFile);
        when(resource.getNewFilename()).thenReturn(jarTestFile.getName());
        fileProcessor.processFileContent(inputStream, resource, status);
        assertFalse(jarTargetFile.exists());
        File testResult = Paths.get(jarTargetFile.getParent()).resolve(jarTestFile.getName()).toFile();
        assertTrue(testResult.exists());
        testResult.deleteOnExit();
    }

    @Test
    @Order(3)
    void maybeBackupFile() throws IOException
    {
        fileProcessor.initializeBackupFolder(status.getJobID());
        fileProcessor.maybeBackupFile(zipEntry.getName(), status);
        assertEquals(1, status.getJobResults().size());

        File backupFile = environment.getPermanentDirectory().toPath().resolve("adminTools").resolve("backup")
            .resolve(String.join("_", status.getJobID()))
            .resolve(targetFile.getName() + ".bak").toFile();
        assertTrue(backupFile.exists());
        inputStream.closeEntry();
    }

    @Test
    @Order(4)
    void maybeBackupFileJar() throws IOException
    {
        fileProcessor.initializeBackupFolder(status.getJobID());
        fileProcessor.maybeBackupFile(jarZipEntry.getName(), status);
        File backupFile = environment.getPermanentDirectory().toPath().resolve("adminTools").resolve("backup")
            .resolve(String.join("_", status.getJobID()))
            .resolve(jarTargetFile.getName() + ".bak").toFile();
        assertEquals(1, status.getJobResults().size());
        assertEquals("adminTools.jobs.upload.backup.success", status.getJobResults().get(0).getMessage());
        assertTrue(backupFile.exists());
    }

    @Test
    @Order(5)
    void maybeBackupFileJarNotFound()
    {
        RuntimeException exception = assertThrows(RuntimeException.class, () -> {
            fileProcessor.maybeBackupFile(jarZipEntry2.getName(), status);
        });
        assertEquals(
            "Unable to correctly assess the original file for bcutil-jdk18on-1.72-client-development-special.jar.",
            exception.getMessage());
        assertEquals(1, status.getJobResults().size());
        assertEquals("adminTools.jobs.upload.assessoriginal.fail", status.getJobResults().get(0).getMessage());
        assertFalse(new File(jarTargetFile2.getAbsolutePath() + ".bak").exists());
    }

    private static void zipFile(File sourceFolder, File outputZip) throws IOException
    {
        try (FileOutputStream fos = new FileOutputStream(outputZip); ZipOutputStream zos = new ZipOutputStream(fos)) {
            zipFiles(sourceFolder, sourceFolder, zos);
        }
    }

    private static void zipFiles(File rootFolder, File sourceFile, ZipOutputStream zos) throws IOException
    {
        if (sourceFile.isDirectory()) {
            // If directory, recursively call for each file in the directory
            for (File file : sourceFile.listFiles()) {
                zipFiles(rootFolder, file, zos);
            }
        } else {
            // If it is a file, add it to the ZIP
            try (FileInputStream fis = new FileInputStream(sourceFile)) {
                // Create a relative path for the file within the ZIP
                String zipEntryName = sourceFile.getAbsolutePath().substring(rootFolder.getAbsolutePath().length() + 1);
                ZipEntry zipEntry =
                    new ZipEntry(zipEntryName.replace("\\", "/")); // Replace \ with / for cross-platform compatibility
                zos.putNextEntry(zipEntry);

                // Write file data to the ZIP entry
                byte[] buffer = new byte[1024];
                int length;
                while ((length = fis.read(buffer)) > 0) {
                    zos.write(buffer, 0, length);
                }
                zos.closeEntry();
            }
        }
    }
}

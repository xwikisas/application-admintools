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
package com.xwiki.admintools.internal.rest;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.inject.Provider;
import javax.management.JMException;
import javax.ws.rs.WebApplicationException;
import javax.ws.rs.core.Response;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.mockito.Mock;
import org.xwiki.csrf.CSRFToken;
import org.xwiki.job.Job;
import org.xwiki.job.JobException;
import org.xwiki.job.JobExecutor;
import org.xwiki.job.JobGroupPath;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.security.authorization.AccessDeniedException;
import org.xwiki.security.authorization.ContextualAuthorizationManager;
import org.xwiki.security.authorization.Right;
import org.xwiki.test.LogLevel;
import org.xwiki.test.annotation.BeforeComponent;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;

import com.xpn.xwiki.XWiki;
import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.web.XWikiRequest;
import com.xwiki.admintools.internal.files.ImportantFilesManager;
import com.xwiki.admintools.internal.files.resources.logs.LogsDataResource;
import com.xwiki.admintools.internal.health.cache.data.CacheDataFlusher;
import com.xwiki.admintools.internal.uploadJob.UploadJob;
import com.xwiki.admintools.internal.uploadJob.UploadJobFileProcessor;
import com.xwiki.admintools.jobs.JobResult;
import com.xwiki.admintools.jobs.PackageUploadJobRequest;
import com.xwiki.admintools.jobs.PackageUploadJobStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit test for {@link DefaultAdminToolsResource}
 *
 * @version $Id$
 */
@ComponentTest
class DefaultAdminToolsResourceTest
{
    private final Map<String, String[]> params = Map.of("noLines", new String[] { "1000" });

    @InjectMockComponents
    private DefaultAdminToolsResource defaultAdminToolsResource;

    private XWikiContext xWikiContext;

    @Mock
    private XWikiRequest xWikiRequest;

    @MockComponent
    private ImportantFilesManager importantFilesManager;

    @MockComponent
    private ContextualAuthorizationManager contextualAuthorizationManager;

    @MockComponent
    private Provider<XWikiContext> contextProvider;

    @MockComponent
    private JobExecutor jobExecutor;

    @MockComponent
    private CacheDataFlusher cacheDataFlusher;

    @MockComponent
    private CSRFToken csrfToken;

    @MockComponent
    private UploadJobFileProcessor uploadJobFileProcessor;

    @Mock
    private DocumentReference user;

    @Mock
    private WikiReference wikiReference;

    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.WARN);

    @Mock
    private XWiki xwiki;

    @Mock
    private Job job;

    @Mock
    private UploadJob uploadJob;

    @Mock
    private PackageUploadJobStatus jobStatus;

    @BeforeComponent
    void beforeComponent()
    {
        // We need this before component because XWikiResource is calling the context in Initialize call.
        this.xWikiContext = mock(XWikiContext.class);
        when(this.contextProvider.get()).thenReturn(this.xWikiContext);
    }

    @BeforeEach
    void setUp()
    {
        when(contextProvider.get()).thenReturn(xWikiContext);
        when(xWikiContext.getUserReference()).thenReturn(user);
        when(xWikiContext.getWikiReference()).thenReturn(wikiReference);
        when(xWikiContext.getRequest()).thenReturn(xWikiRequest);
        when(xWikiRequest.getParameterMap()).thenReturn(params);
        when(xWikiRequest.getHeader("XWiki-Form-Token")).thenReturn("formToken");
        when(csrfToken.isTokenValid("formToken")).thenReturn(true);
    }

    @Test
    void getFile() throws Exception
    {
        when(importantFilesManager.getFile("resource_hint", params)).thenReturn(new byte[] { 2 });
        assertEquals(200, defaultAdminToolsResource.getFile("resource_hint").getStatus());
    }

    @Test
    void getFileNotFound() throws Exception
    {
        when(importantFilesManager.getFile("resource_hint", params)).thenThrow(new IOException("FILE NOT FOUND"));

        assertEquals(404, defaultAdminToolsResource.getFile("resource_hint").getStatus());
        assertEquals(
            "Error while handling file from DataResource [resource_hint]. Root cause: [IOException: FILE NOT FOUND]",
            logCapture.getMessage(0));
    }

    @Test
    void getFileDownloadManagerError()
    {
        WebApplicationException exception = assertThrows(WebApplicationException.class, () -> {
            this.defaultAdminToolsResource.getFile("resource_hint");
        });
        assertEquals(500, exception.getResponse().getStatus());
        assertEquals("Failed to get data from DataResource [resource_hint]. Root cause: "
            + "[NullPointerException: Cannot read the array length because \"buf\" is null]", logCapture.getMessage(0));
    }

    @Test
    void getFileNotAdmin() throws AccessDeniedException
    {
        doThrow(new AccessDeniedException(Right.ADMIN, user, null)).when(contextualAuthorizationManager)
            .checkAccess(Right.ADMIN);
        WebApplicationException exception = assertThrows(WebApplicationException.class, () -> {
            this.defaultAdminToolsResource.getFile("resource_hint");
        });
        assertEquals(401, exception.getResponse().getStatus());
        assertEquals("Failed to get file from DataResource [resource_hint] due to restricted rights.",
            logCapture.getMessage(0));
    }

    @Test
    void getFiles() throws Exception
    {
        Map<String, String[]> formParameters = new HashMap<>();
        when(xWikiRequest.getParameterMap()).thenReturn(formParameters);
        when(importantFilesManager.getFilesArchive(formParameters)).thenReturn(new byte[] { 2 });

        assertEquals(200, defaultAdminToolsResource.getFiles().getStatus());
    }

    @Test
    void getFilesDownloadManagerError() throws Exception
    {
        Map<String, String[]> formParameters = new HashMap<>();
        when(xWikiRequest.getParameterMap()).thenReturn(formParameters);
        when(importantFilesManager.getFilesArchive(formParameters)).thenThrow(
            new Exception("DOWNLOAD MANAGER EXCEPTION"));
        WebApplicationException exception = assertThrows(WebApplicationException.class, () -> {
            defaultAdminToolsResource.getFiles();
        });
        assertEquals(500, exception.getResponse().getStatus());
        assertEquals("Failed to get zip archive. Root cause: [Exception: DOWNLOAD MANAGER EXCEPTION]",
            logCapture.getMessage(0));
    }

    @Test
    void getFilesNotAdmin() throws AccessDeniedException
    {
        doThrow(new AccessDeniedException(Right.ADMIN, user, null)).when(contextualAuthorizationManager)
            .checkAccess(Right.ADMIN);
        WebApplicationException exception = assertThrows(WebApplicationException.class, () -> {
            this.defaultAdminToolsResource.getFiles();
        });
        assertEquals(401, exception.getResponse().getStatus());
        assertEquals("Failed to get files due to restricted rights.", logCapture.getMessage(0));
    }

    @Test
    void getLastLogs() throws Exception
    {
        when(importantFilesManager.getFile(LogsDataResource.HINT, params)).thenReturn(new byte[] { 2 });
        assertEquals(200, defaultAdminToolsResource.getFile(LogsDataResource.HINT).getStatus());
    }

    @Test
    void getLastLogsNoInput() throws Exception
    {
        when(importantFilesManager.getFile(LogsDataResource.HINT, params)).thenReturn(new byte[] { 2 });
        when(xWikiRequest.getParameter("noLines")).thenReturn("");
        assertEquals(200, defaultAdminToolsResource.getFile(LogsDataResource.HINT).getStatus());
    }

    @Test
    void flushCacheNoRights() throws AccessDeniedException
    {
        doThrow(new AccessDeniedException(Right.ADMIN, user, null)).when(contextualAuthorizationManager)
            .checkAccess(Right.ADMIN);
        WebApplicationException exception = assertThrows(WebApplicationException.class, () -> {
            this.defaultAdminToolsResource.flushCache();
        });
        assertEquals(401, exception.getResponse().getStatus());
        assertEquals("Failed to flush the cache due to restricted rights.", logCapture.getMessage(0));
    }

    @Test
    void flushCache()
    {
        when(xWikiContext.getWiki()).thenReturn(xwiki);
        assertEquals(200, defaultAdminToolsResource.flushCache().getStatus());
    }

    @Test
    void uploadPackageArchiveNoRights() throws AccessDeniedException
    {
        doThrow(new AccessDeniedException(Right.ADMIN, user, null)).when(contextualAuthorizationManager)
            .checkAccess(Right.ADMIN);
        WebApplicationException exception = assertThrows(WebApplicationException.class, () -> {
            this.defaultAdminToolsResource.uploadPackageArchive("", "");
        });
        assertEquals(401, exception.getResponse().getStatus());
        assertEquals("Failed to begin the package upload due to insufficient rights.", logCapture.getMessage(0));
    }

    @Test
    void uploadPackageArchiveInvalidFormToken() throws Exception
    {
        when(csrfToken.isTokenValid("formToken")).thenReturn(false);
        assertEquals(403, defaultAdminToolsResource.uploadPackageArchive("attachReference", "startTime").getStatus());
        assertEquals("Security exception while trying to upload package. Root cause: [Invalid or missing form token.].",
            logCapture.getMessage(0));
        verify(jobExecutor, never()).execute(any(), any());
        verify(contextualAuthorizationManager, never()).checkAccess(any());
    }

    @Test
    void uploadPackageArchiveMissingFormToken() throws Exception
    {
        when(xWikiRequest.getHeader("XWiki-Form-Token")).thenReturn(null);
        assertEquals(403, defaultAdminToolsResource.uploadPackageArchive("attachReference", "startTime").getStatus());
        assertEquals("Security exception while trying to upload package. Root cause: [Invalid or missing form token.].",
            logCapture.getMessage(0));
        verify(jobExecutor, never()).execute(any(), any());
    }

    @Test
    void uploadPackageArchiveNoProgrammingRights() throws Exception
    {
        doThrow(new AccessDeniedException(Right.PROGRAM, user, null)).when(contextualAuthorizationManager)
            .checkAccess(Right.PROGRAM);
        WebApplicationException exception = assertThrows(WebApplicationException.class, () -> {
            this.defaultAdminToolsResource.uploadPackageArchive("attachReference", "startTime");
        });
        assertEquals(401, exception.getResponse().getStatus());
        assertEquals("Failed to begin the package upload due to insufficient rights.", logCapture.getMessage(0));
        verify(jobExecutor, never()).execute(any(), any());
    }

    @Test
    void flushEndpointsInvalidFormToken() throws Exception
    {
        when(csrfToken.isTokenValid("formToken")).thenReturn(false);
        when(xWikiContext.getWiki()).thenReturn(xwiki);

        assertEquals(403, defaultAdminToolsResource.flushCache().getStatus());
        assertEquals(403, defaultAdminToolsResource.flushJMXCache().getStatus());
        assertEquals(403, defaultAdminToolsResource.flushJMXEntryCache("cacheName").getStatus());
        assertEquals(
            "Security exception while trying to flush instance cache. Root cause: [Invalid or missing form token.].",
            logCapture.getMessage(0));
        assertEquals(
            "Security exception while trying to flush JMX caches. Root cause: [Invalid or missing form token.].",
            logCapture.getMessage(1));
        assertEquals("Security exception while trying to flush JMX cache [cacheName]. Root cause: "
            + "[Invalid or missing form token.].", logCapture.getMessage(2));
        verify(xwiki, never()).flushCache(any());
        verify(cacheDataFlusher, never()).clearAllCache();
        verify(cacheDataFlusher, never()).clearCache(any());
        verify(contextualAuthorizationManager, never()).checkAccess(any());
    }

    @Test
    void uploadPackageArchiveNotFromPackagesStore() throws Exception
    {
        when(uploadJobFileProcessor.resolvePackageReference("xwiki:Sandbox.WebHome@package.zip")).thenThrow(
            new IllegalArgumentException("The package must be an attachment of [xwiki:AdminTools.Code.PackagesStore]."));
        assertEquals(400,
            defaultAdminToolsResource.uploadPackageArchive("xwiki:Sandbox.WebHome@package.zip", "startTime")
                .getStatus());
        assertEquals("Failed to begin the package upload. Root cause: [IllegalArgumentException: The package must be "
            + "an attachment of [xwiki:AdminTools.Code.PackagesStore].]", logCapture.getMessage(0));
        verify(jobExecutor, never()).execute(any(), any());
    }

    @Test
    void uploadPackageArchiveNoJob() throws JobException
    {
        List<String> jobId = List.of("adminTools", "import", "attachReference", "startTime");
        when(jobExecutor.getJob(jobId)).thenReturn(null);
        when(jobExecutor.execute(eq(UploadJob.JOB_TYPE), any(PackageUploadJobRequest.class))).thenReturn(uploadJob);
        JobGroupPath groupPath = new JobGroupPath(List.of("adminTools", "upload"));
        when(uploadJob.getGroupPath()).thenReturn(groupPath);
        when(this.jobExecutor.getCurrentJob(groupPath)).thenReturn(job);
        when(uploadJob.getStatus()).thenReturn(jobStatus);
        assertEquals(202, defaultAdminToolsResource.uploadPackageArchive("attachReference", "startTime").getStatus());
        verify(jobStatus, times(1)).addLog(any(JobResult.class));
    }

    @Test
    void uploadPackageArchiveJobFound()
    {
        List<String> jobId = List.of("adminTools", "upload", "attachReference", "startTime");
        when(jobExecutor.getJob(jobId)).thenReturn(job);

        assertEquals(102, defaultAdminToolsResource.uploadPackageArchive("attachReference", "startTime").getStatus());
    }

    @Test
    void uploadPackageArchiveError() throws JobException
    {
        List<String> jobId = List.of("adminTools", "upload", "attachReference", "startTime");
        when(jobExecutor.getJob(jobId)).thenReturn(null);
        when(jobExecutor.execute(UploadJob.JOB_TYPE, new PackageUploadJobRequest("attachReference", jobId))).thenThrow(
            new JobException("error when executing the job"));

        WebApplicationException exception = assertThrows(WebApplicationException.class, () -> {
            defaultAdminToolsResource.uploadPackageArchive("attachReference", "startTime");
        });
        assertEquals(500, exception.getResponse().getStatus());
        assertEquals("Failed to begin package upload job. Root cause: [JobException: error when executing the job]",
            logCapture.getMessage(0));
    }

    @Test
    void flushJMXCacheNoRights() throws AccessDeniedException
    {
        doThrow(new AccessDeniedException(Right.ADMIN, user, null)).when(contextualAuthorizationManager)
            .checkAccess(Right.ADMIN);
        WebApplicationException exception = assertThrows(WebApplicationException.class, () -> {
            this.defaultAdminToolsResource.flushJMXCache();
        });
        assertEquals(401, exception.getResponse().getStatus());
        assertEquals("Failed to flush JMX caches due to restricted rights.", logCapture.getMessage(0));
    }

    @Test
    void flushJMXCache() throws JMException, IOException
    {
        when(cacheDataFlusher.clearAllCache()).thenReturn(true);
        Response response = defaultAdminToolsResource.flushJMXCache();
        assertEquals(200, response.getStatus());
        assertTrue((Boolean) response.getEntity());
    }

    @Test
    void flushJMXCacheErrors() throws JMException, IOException
    {
        when(cacheDataFlusher.clearAllCache()).thenReturn(false);
        Response response = defaultAdminToolsResource.flushJMXCache();
        assertEquals(200, response.getStatus());
        assertFalse((Boolean) response.getEntity());
    }

    @Test
    void flushJMXEntryCacheNoRights() throws AccessDeniedException
    {
        doThrow(new AccessDeniedException(Right.PROGRAM, user, null)).when(contextualAuthorizationManager)
            .checkAccess(Right.PROGRAM);
        WebApplicationException exception = assertThrows(WebApplicationException.class, () -> {
            this.defaultAdminToolsResource.flushJMXEntryCache("test");
        });
        assertEquals(401, exception.getResponse().getStatus());
        assertEquals("Failed to flush JMX cache due to restricted rights.", logCapture.getMessage(0));
    }

    @Test
    void flushJMXEntryCache() throws JMException, IOException
    {
        when(cacheDataFlusher.clearCache("test")).thenReturn(true);
        assertEquals(200, defaultAdminToolsResource.flushJMXEntryCache("test").getStatus());
    }

    @Test
    void flushJMXEntryCacheNotFound() throws JMException, IOException
    {
        when(cacheDataFlusher.clearCache("test")).thenReturn(false);
        assertEquals(404, defaultAdminToolsResource.flushJMXEntryCache("test").getStatus());
        assertEquals("[test] JMX cache not found.", logCapture.getMessage(0));
    }
}

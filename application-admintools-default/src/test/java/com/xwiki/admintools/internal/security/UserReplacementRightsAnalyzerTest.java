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
package com.xwiki.admintools.internal.security;

import java.util.List;

import javax.inject.Named;
import javax.inject.Provider;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.mockito.Mock;
import org.xwiki.model.document.DocumentAuthors;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.ObjectReference;
import org.xwiki.model.reference.WikiReference;
import org.xwiki.platform.security.requiredrights.RequiredRight;
import org.xwiki.platform.security.requiredrights.RequiredRightAnalysisResult;
import org.xwiki.platform.security.requiredrights.RequiredRightAnalyzer;
import org.xwiki.rendering.block.Block;
import org.xwiki.rendering.block.WordBlock;
import org.xwiki.security.authorization.AccessDeniedException;
import org.xwiki.security.authorization.AuthorizationManager;
import org.xwiki.security.authorization.ContextualAuthorizationManager;
import org.xwiki.security.authorization.Right;
import org.xwiki.test.LogLevel;
import org.xwiki.test.junit5.LogCaptureExtension;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.InjectMockComponents;
import org.xwiki.test.junit5.mockito.MockComponent;
import org.xwiki.user.UserReference;
import org.xwiki.user.UserReferenceSerializer;

import com.xpn.xwiki.XWiki;
import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.doc.XWikiDocument;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link UserReplacementRightsAnalyzer}.
 *
 * @version $Id$
 */
@ComponentTest
class UserReplacementRightsAnalyzerTest
{
    private static final DocumentReference DOCUMENT = new DocumentReference("wiki", "Space", "Page");

    private static final ObjectReference OBJECT = new ObjectReference("XWiki.StyleSheetExtension[0]", DOCUMENT);

    private static final DocumentReference OLD_USER = new DocumentReference("wiki", "XWiki", "OldUser");

    private static final DocumentReference PROGRAMMING_USER = new DocumentReference("xwiki", "XWiki", "Admin");

    private static final DocumentReference SCRIPT_AUTHOR = new DocumentReference("xwiki", "XWiki", "ScriptAuthor");

    private static final WikiReference MAIN_WIKI = new WikiReference("xwiki");

    private static final DocumentReference PLAIN_USER = new DocumentReference("wiki", "XWiki", "PlainUser");

    private static final Block GROOVY_SUMMARY = new WordBlock("groovy");

    private static final Block STYLE_SUMMARY = new WordBlock("style");

    private static final RequiredRightAnalysisResult CONTENT_RESULT =
        new RequiredRightAnalysisResult(DOCUMENT, () -> GROOVY_SUMMARY, () -> GROOVY_SUMMARY,
            List.of(RequiredRight.PROGRAM));

    private static final RequiredRightAnalysisResult OBJECT_RESULT =
        new RequiredRightAnalysisResult(OBJECT, () -> STYLE_SUMMARY, () -> STYLE_SUMMARY,
            List.of(RequiredRight.WIKI_ADMIN));

    @InjectMockComponents
    private UserReplacementRightsAnalyzer analyzer;

    @MockComponent
    private Provider<XWikiContext> xcontextProvider;

    @MockComponent
    private Provider<RequiredRightAnalyzer<XWikiDocument>> requiredRightAnalyzerProvider;

    @MockComponent
    private AuthorizationManager authorizationManager;

    @MockComponent
    private ContextualAuthorizationManager contextualAuthorizationManager;

    @MockComponent
    @Named("document")
    private UserReferenceSerializer<DocumentReference> userReferenceSerializer;

    @Mock
    private RequiredRightAnalyzer<XWikiDocument> requiredRightAnalyzer;

    @RegisterExtension
    private LogCaptureExtension logCapture = new LogCaptureExtension(LogLevel.WARN);

    @Mock
    private XWikiDocument document;

    @BeforeEach
    void setUp() throws Exception
    {
        XWikiContext xcontext = mock(XWikiContext.class);
        XWiki xwiki = mock(XWiki.class);
        when(this.xcontextProvider.get()).thenReturn(xcontext);
        when(xcontext.getWiki()).thenReturn(xwiki);
        when(xwiki.getDocument(DOCUMENT, xcontext)).thenReturn(this.document);
        when(this.document.clone()).thenReturn(this.document);

        // The old user is both the content author and the metadata author of the document.
        UserReference oldUserReference = mock(UserReference.class);
        DocumentAuthors authors = mock(DocumentAuthors.class);
        when(this.document.getAuthors()).thenReturn(authors);
        when(authors.getContentAuthor()).thenReturn(oldUserReference);
        when(authors.getEffectiveMetadataAuthor()).thenReturn(oldUserReference);
        when(this.userReferenceSerializer.serialize(oldUserReference)).thenReturn(OLD_USER);

        when(this.requiredRightAnalyzerProvider.get()).thenReturn(this.requiredRightAnalyzer);
        when(this.requiredRightAnalyzer.analyze(this.document)).thenReturn(List.of(CONTENT_RESULT, OBJECT_RESULT));

        // The old user is a wiki admin without programming right.
        when(this.authorizationManager.hasAccess(Right.PROGRAM, PROGRAMMING_USER, DOCUMENT)).thenReturn(true);
        when(this.authorizationManager.hasAccess(Right.ADMIN, PROGRAMMING_USER, DOCUMENT.getWikiReference()))
            .thenReturn(true);
        when(this.authorizationManager.hasAccess(Right.ADMIN, OLD_USER, DOCUMENT.getWikiReference()))
            .thenReturn(true);
    }

    @Test
    void contentGainsProgrammingRightWhenContentAuthorIsReplaced() throws Exception
    {
        List<UserReplacementRightsChange> changes =
            this.analyzer.getRightsChanges(DOCUMENT, List.of("contentAuthor"), PROGRAMMING_USER);

        assertEquals(1, changes.size());
        UserReplacementRightsChange change = changes.get(0);
        assertEquals(DOCUMENT, change.getEntityReference());
        assertEquals(Right.PROGRAM, change.getRight());
        assertTrue(change.isGranted());
        assertFalse(change.isManualReviewNeeded());
        assertEquals(GROOVY_SUMMARY, change.getSummaryMessage());
        assertEquals(1, change.getCount());
    }

    @Test
    void identicalChangesAreListedOnceWithTheirCount() throws Exception
    {
        // Two macros of the same kind in the content give two equal results; the object gives a different one.
        RequiredRightAnalysisResult secondMacro = new RequiredRightAnalysisResult(DOCUMENT,
            () -> new WordBlock("groovy"), () -> GROOVY_SUMMARY, List.of(RequiredRight.PROGRAM));
        when(this.requiredRightAnalyzer.analyze(this.document))
            .thenReturn(List.of(CONTENT_RESULT, OBJECT_RESULT, secondMacro));
        when(this.authorizationManager.hasAccess(Right.ADMIN, PROGRAMMING_USER, DOCUMENT.getWikiReference()))
            .thenReturn(false);

        List<UserReplacementRightsChange> changes =
            this.analyzer.getRightsChanges(DOCUMENT, List.of("author", "contentAuthor"), PROGRAMMING_USER);

        assertEquals(2, changes.size());
        assertEquals(DOCUMENT, changes.get(0).getEntityReference());
        assertEquals(2, changes.get(0).getCount());
        assertEquals(OBJECT, changes.get(1).getEntityReference());
        assertEquals(1, changes.get(1).getCount());
    }

    @Test
    void objectLosesAdminRightWhenAuthorIsReplaced() throws Exception
    {
        List<UserReplacementRightsChange> changes =
            this.analyzer.getRightsChanges(DOCUMENT, List.of("author"), PLAIN_USER);

        assertEquals(1, changes.size());
        UserReplacementRightsChange change = changes.get(0);
        assertEquals(OBJECT, change.getEntityReference());
        assertEquals(Right.ADMIN, change.getRight());
        assertFalse(change.isGranted());
        assertEquals(STYLE_SUMMARY, change.getSummaryMessage());
    }

    @Test
    void bothFieldsReplacedReportsContentAndObjectChanges() throws Exception
    {
        List<UserReplacementRightsChange> changes =
            this.analyzer.getRightsChanges(DOCUMENT, List.of("author", "contentAuthor", "creator"), PLAIN_USER);

        // The plain user has neither programming right, which the old user also lacks, nor admin right.
        assertEquals(1, changes.size());
        assertEquals(OBJECT, changes.get(0).getEntityReference());
        assertFalse(changes.get(0).isGranted());
    }

    @Test
    void objectsAreNotComparedWhenOnlyTheContentAuthorIsReplaced() throws Exception
    {
        // The plain user lacks the admin right the object needs, but the object keeps its author.
        assertEquals(List.of(),
            this.analyzer.getRightsChanges(DOCUMENT, List.of("contentAuthor"), PLAIN_USER));
    }

    @Test
    void replacingTheCreatorChangesNoRight() throws Exception
    {
        assertEquals(List.of(), this.analyzer.getRightsChanges(DOCUMENT, List.of("creator"), PROGRAMMING_USER));
        // The analysis parses the whole document: it must be skipped when no author changes.
        verify(this.requiredRightAnalyzer, never()).analyze(any());
    }

    @Test
    void replacingAUserWithItselfChangesNoRight() throws Exception
    {
        assertEquals(List.of(),
            this.analyzer.getRightsChanges(DOCUMENT, List.of("author", "contentAuthor"), OLD_USER));
    }

    @Test
    void missingAnalyzerIsReportedAsAnalysisFailure() throws Exception
    {
        when(this.requiredRightAnalyzerProvider.get()).thenThrow(new RuntimeException("No analyzer"));

        assertNull(this.analyzer.getRightsChanges(DOCUMENT, List.of("contentAuthor"), PROGRAMMING_USER));
        assertEquals("Failed to analyze the rights required by document [wiki:Space.Page]. Root cause: "
            + "[RuntimeException: No analyzer]", this.logCapture.getMessage(0));
    }

    @Test
    void scriptAuthorWithoutProgrammingRightIsDenied() throws Exception
    {
        AccessDeniedException denied = new AccessDeniedException(Right.PROGRAM, SCRIPT_AUTHOR, MAIN_WIKI);
        doThrow(denied).when(this.contextualAuthorizationManager).checkAccess(Right.PROGRAM);

        assertEquals(denied, assertThrows(AccessDeniedException.class,
            () -> this.analyzer.getRightsChanges(DOCUMENT, List.of("contentAuthor"), PROGRAMMING_USER)));
        // A denied user must not learn anything about the document.
        verify(this.requiredRightAnalyzer, never()).analyze(any());
    }
}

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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import javax.inject.Inject;
import javax.inject.Named;
import javax.inject.Provider;
import javax.inject.Singleton;

import org.apache.commons.lang3.exception.ExceptionUtils;
import org.slf4j.Logger;
import org.xwiki.component.annotation.Component;
import org.xwiki.model.EntityType;
import org.xwiki.model.document.DocumentAuthors;
import org.xwiki.model.reference.DocumentReference;
import org.xwiki.model.reference.EntityReference;
import org.xwiki.platform.security.requiredrights.RequiredRight;
import org.xwiki.platform.security.requiredrights.RequiredRightAnalysisResult;
import org.xwiki.platform.security.requiredrights.RequiredRightAnalyzer;
import org.xwiki.platform.security.requiredrights.RequiredRightsException;
import org.xwiki.security.authorization.AccessDeniedException;
import org.xwiki.security.authorization.AuthorizationManager;
import org.xwiki.security.authorization.ContextualAuthorizationManager;
import org.xwiki.security.authorization.Right;
import org.xwiki.user.UserReferenceSerializer;

import com.xpn.xwiki.XWikiContext;
import com.xpn.xwiki.XWikiException;
import com.xpn.xwiki.doc.XWikiDocument;

/**
 * Computes the rights that the content of a document gains or loses when users are replaced in its author fields.
 *
 * @version $Id$
 * @since 1.4.4
 */
@Component(roles = UserReplacementRightsAnalyzer.class)
@Singleton
public class UserReplacementRightsAnalyzer
{
    private static final String CONTENT_AUTHOR_FIELD = "contentAuthor";

    private static final String AUTHOR_FIELD = "author";

    private static final Set<EntityType> OBJECT_ENTITY_TYPES = Set.of(EntityType.OBJECT, EntityType.OBJECT_PROPERTY);

    @Inject
    private Provider<XWikiContext> xcontextProvider;

    @Inject
    private Provider<RequiredRightAnalyzer<XWikiDocument>> requiredRightAnalyzerProvider;

    @Inject
    private AuthorizationManager authorizationManager;

    @Inject
    private ContextualAuthorizationManager contextualAuthorizationManager;

    @Inject
    @Named("document")
    private UserReferenceSerializer<DocumentReference> userReferenceSerializer;

    @Inject
    private Logger logger;

    /**
     * Computes the rights that change when the given fields of a document are set to a new user.
     *
     * @param documentReference the document whose users are replaced
     * @param fields the fields that are set to the new user: {@code "author"}, {@code "contentAuthor"}
     *     or {@code creator}
     * @param newUser the user that replaces the current value of the fields
     * @return the rights that parts of the document gain or lose, empty if none changes, or {@code null} if the
     *     document could not be analyzed
     * @throws AccessDeniedException if the author of the calling script does not have programming right
     */
    public List<UserReplacementRightsChange> getRightsChanges(DocumentReference documentReference,
        Collection<String> fields, DocumentReference newUser) throws AccessDeniedException
    {
        this.contextualAuthorizationManager.checkAccess(Right.PROGRAM);
        try {
            return computeRightsChanges(documentReference, fields, newUser, this.xcontextProvider.get());
        } catch (XWikiException | RequiredRightsException e) {
            this.logger.warn("Failed to analyze the rights required by document [{}]. Root cause: [{}]",
                documentReference, ExceptionUtils.getRootCauseMessage(e));
            return null;
        }
    }

    private List<UserReplacementRightsChange> computeRightsChanges(DocumentReference documentReference,
        Collection<String> fields, DocumentReference newUser, XWikiContext xcontext)
        throws XWikiException, RequiredRightsException
    {
        XWikiDocument document = xcontext.getWiki().getDocument(documentReference, xcontext).clone();
        DocumentAuthors authors = document.getAuthors();
        DocumentReference contentAuthor = this.userReferenceSerializer.serialize(authors.getContentAuthor());
        DocumentReference metadataAuthor = this.userReferenceSerializer.serialize(authors.getEffectiveMetadataAuthor());
        // Only the fields the user selected are replaced.
        DocumentReference newContentAuthor = fields.contains(CONTENT_AUTHOR_FIELD) ? newUser : contentAuthor;
        DocumentReference newMetadataAuthor = fields.contains(AUTHOR_FIELD) ? newUser : metadataAuthor;

        if (Objects.equals(contentAuthor, newContentAuthor) && Objects.equals(metadataAuthor, newMetadataAuthor)) {
            return List.of();
        }

        // The same change can be found several times (e.g. once per Velocity macro). The key is the list of what
        // identifies a change (element, right, gained or lost, manual review, summary), so a repeated change is
        // counted on its first entry instead of being listed again.
        Map<List<Object>, UserReplacementRightsChange> changes = new LinkedHashMap<>();

        for (RequiredRightAnalysisResult result : getRequiredRightAnalyzer().analyze(document)) {
            boolean isObjectResult = OBJECT_ENTITY_TYPES.contains(result.getEntityReference().getType());
            DocumentReference currentAuthor = isObjectResult ? metadataAuthor : contentAuthor;
            DocumentReference newAuthor = isObjectResult ? newMetadataAuthor : newContentAuthor;
            if (!Objects.equals(currentAuthor, newAuthor)) {
                for (RequiredRight requiredRight : result.getRequiredRights()) {
                    addChange(changes, result, requiredRight, currentAuthor, newAuthor);
                }
            }
        }
        return new ArrayList<>(changes.values());
    }

    private void addChange(Map<List<Object>, UserReplacementRightsChange> changes, RequiredRightAnalysisResult result,
        RequiredRight requiredRight, DocumentReference currentAuthor, DocumentReference newAuthor)
    {
        Right right = requiredRight.getRight();
        EntityReference entity = result.getEntityReference().extractReference(requiredRight.getEntityType());
        boolean hadAccess = this.authorizationManager.hasAccess(right, currentAuthor, entity);
        boolean hasAccess = this.authorizationManager.hasAccess(right, newAuthor, entity);
        if (hadAccess == hasAccess) {
            return;
        }

        List<Object> key = Arrays.asList(result.getEntityReference(), right, hasAccess,
            requiredRight.isManualReviewNeeded(), result.getSummaryMessage());
        UserReplacementRightsChange existing = changes.get(key);
        if (existing == null) {
            changes.put(key, new UserReplacementRightsChange(result, requiredRight, hasAccess));
        } else {
            existing.incrementCount();
        }
    }

    private RequiredRightAnalyzer<XWikiDocument> getRequiredRightAnalyzer() throws RequiredRightsException
    {
        try {
            return this.requiredRightAnalyzerProvider.get();
        } catch (RuntimeException e) {
            throw new RequiredRightsException("The required rights analyzer is not available.", e);
        }
    }
}

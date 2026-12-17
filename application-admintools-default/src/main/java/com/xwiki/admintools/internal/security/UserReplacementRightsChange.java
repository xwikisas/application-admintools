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

import org.xwiki.model.reference.EntityReference;
import org.xwiki.platform.security.requiredrights.RequiredRight;
import org.xwiki.platform.security.requiredrights.RequiredRightAnalysisResult;
import org.xwiki.rendering.block.Block;
import org.xwiki.security.authorization.Right;

/**
 * A right that a part of a document gains or loses when the users of the document are replaced.
 *
 * @version $Id$
 * @since 1.4.4
 */
public class UserReplacementRightsChange
{
    private final RequiredRightAnalysisResult analysisResult;

    private final RequiredRight requiredRight;

    private final boolean granted;

    private int count = 1;

    /**
     * @param analysisResult the part of the document that requires the right
     * @param requiredRight the right that changes
     * @param granted {@code true} if the part gains the right, {@code false} if it loses it
     */
    public UserReplacementRightsChange(RequiredRightAnalysisResult analysisResult, RequiredRight requiredRight,
        boolean granted)
    {
        this.analysisResult = analysisResult;
        this.requiredRight = requiredRight;
        this.granted = granted;
    }

    /**
     * Counts one more element of the document that gains or loses the right the same way, for instance another
     * Velocity macro of the same content.
     */
    public void incrementCount()
    {
        this.count++;
    }

    /**
     * @return the reference of the part of the document that requires the right: the document itself, an object
     *     or an object property
     */
    public EntityReference getEntityReference()
    {
        return this.analysisResult.getEntityReference();
    }

    /**
     * @return the right that changes
     */
    public Right getRight()
    {
        return this.requiredRight.getRight();
    }

    /**
     * @return {@code true} if the part of the document gains the right, {@code false} if it loses it
     */
    public boolean isGranted()
    {
        return this.granted;
    }

    /**
     * @return how many elements of the document gain or lose the right the same way
     */
    public int getCount()
    {
        return this.count;
    }

    /**
     * @return {@code true} if the right might not be needed, and only a person reading the content can tell
     */
    public boolean isManualReviewNeeded()
    {
        return this.requiredRight.isManualReviewNeeded();
    }

    /**
     * @return a short description of the content that requires the right
     */
    public Block getSummaryMessage()
    {
        return this.analysisResult.getSummaryMessage();
    }
}

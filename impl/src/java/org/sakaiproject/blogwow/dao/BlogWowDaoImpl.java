/**
 * Copyright (c) 2003-2020 The Apereo Foundation
 *
 * Licensed under the Educational Community License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *             http://opensource.org/licenses/ecl2
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.sakaiproject.blogwow.dao;

import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.query.SelectionQuery;
import org.sakaiproject.blogwow.constants.BlogConstants;
import org.sakaiproject.blogwow.model.BlogWowBlog;
import org.sakaiproject.blogwow.model.BlogWowComment;
import org.sakaiproject.blogwow.model.BlogWowEntry;

import lombok.Setter;

public class BlogWowDaoImpl implements BlogWowDao {

    @Setter
    private SessionFactory sessionFactory;

    @Override
    public <T> T findById(Class<T> type, String id) {
        return id == null ? null : session().find(type, id);
    }

    @Override
    public void save(Object entity) {
        if (sessionFactory.getPersistenceUnitUtil().getIdentifier(entity) == null) {
            session().persist(entity);
        } else {
            session().merge(entity);
        }
    }

    @Override
    public void delete(Object entity) {
        session().remove(entity);
    }

    @Override
    public List<BlogWowBlog> findBlogsByLocationAndOwner(String locationId, String ownerId) {
        return session().createSelectionQuery(
                "from BlogWowBlog b where b.location = :location and b.ownerId = :owner", BlogWowBlog.class)
                .setParameter("location", locationId)
                .setParameter("owner", ownerId)
                .getResultList();
    }

    @Override
    public List<BlogWowBlog> findBlogs(String locationId, String sortProperty, boolean ascending, int start, int limit) {
        String hql = "from BlogWowBlog b";
        if (locationId != null) {
            hql += " where b.location = :location";
        }
        SelectionQuery<BlogWowBlog> query = orderedQuery(hql, BlogWowBlog.class, "b", sortProperty, ascending);
        if (locationId != null) {
            query.setParameter("location", locationId);
        }
        return page(query, start, limit);
    }

    @Override
    public List<BlogWowComment> findComments(String entryId, String sortProperty, boolean ascending, int start, int limit) {
        SelectionQuery<BlogWowComment> query = orderedQuery(
                "from BlogWowComment c where c.entry.id = :entryId", BlogWowComment.class, "c", sortProperty, ascending);
        query.setParameter("entryId", entryId);
        return page(query, start, limit);
    }

    @Override
    public List<BlogWowEntry> findEntries(String[] blogIds, String sortProperty, boolean ascending, Date createdSince, int start, int limit) {
        Map<String, Object> parameters = new HashMap<>();
        String hql = "from BlogWowEntry e where 1 = 1";
        if (hasValues(blogIds)) {
            hql += " and e.blog.id in (:blogIds)";
            parameters.put("blogIds", Arrays.asList(blogIds));
        }
        if (createdSince != null) {
            hql += " and e.dateCreated >= :createdSince";
            parameters.put("createdSince", createdSince);
        }
        SelectionQuery<BlogWowEntry> query = orderedQuery(hql, BlogWowEntry.class, "e", sortProperty, ascending);
        query.setProperties(parameters);
        return page(query, start, limit);
    }

    @Override
    public int countEntries(String blogId) {
        return Math.toIntExact(session().createSelectionQuery(
                "select count(e) from BlogWowEntry e where e.blog.id = :blogId", Long.class)
                .setParameter("blogId", blogId)
                .getSingleResult());
    }

    @Override
    public List<String> getLocationsForBlogsIds(String[] blogIds) {
        if (!hasValues(blogIds)) {
            return List.of();
        }
        return session().createSelectionQuery(
                "select distinct b.location from BlogWowBlog b where b.id in (:blogIds) order by b.location", String.class)
                .setParameterList("blogIds", blogIds)
                .getResultList();
    }

    @Override
    public List<BlogWowEntry> getBlogPermEntries(String[] blogIds, String userId, String[] readLocations,
            String[] readAnyLocations, String sortProperty, boolean ascending, int start, int limit) {
        return findVisibleEntries(blogIds, userId, readLocations, readAnyLocations, sortProperty, ascending, null, start, limit);
    }

    @Override
    public List<BlogWowEntry> getBlogPermEntries(String[] blogIds, String userId, String[] readLocations,
            String[] readAnyLocations, String sortProperty, boolean ascending, Date start, int limit) {
        return findVisibleEntries(blogIds, userId, readLocations, readAnyLocations, sortProperty, ascending, start, 0, limit);
    }

    @Override
    public Integer getBlogPermCount(String[] blogIds, String userId, String[] readLocations, String[] readAnyLocations) {
        if (!hasValues(blogIds)) {
            return 0;
        }
        Map<String, Object> parameters = new HashMap<>();
        String hql = "select count(e)" + visibleEntries(blogIds, userId, readLocations, readAnyLocations, parameters);
        return Math.toIntExact(session().createSelectionQuery(hql, Long.class).setProperties(parameters).getSingleResult());
    }

    private List<BlogWowEntry> findVisibleEntries(String[] blogIds, String userId, String[] readLocations, String[] readAnyLocations,
            String sortProperty, boolean ascending, Date createdSince, int start, int limit) {
        if (!hasValues(blogIds)) {
            return List.of();
        }
        Map<String, Object> parameters = new HashMap<>();
        String hql = "select e" + visibleEntries(blogIds, userId, readLocations, readAnyLocations, parameters);
        if (createdSince != null) {
            hql += " and e.dateCreated >= :createdSince";
            parameters.put("createdSince", createdSince);
        }
        if (sortProperty == null) {
            sortProperty = "dateCreated";
            ascending = false;
        }
        SelectionQuery<BlogWowEntry> query = orderedQuery(hql, BlogWowEntry.class, "e", sortProperty, ascending);
        query.setProperties(parameters);
        return page(query, start, limit);
    }

    private static String visibleEntries(String[] blogIds, String userId, String[] readLocations, String[] readAnyLocations,
            Map<String, Object> parameters) {
        String hql = " from BlogWowEntry e join e.blog b where b.id in (:blogIds) and (e.privacySetting = :privacyPublic";
        parameters.put("blogIds", Arrays.asList(blogIds));
        parameters.put("privacyPublic", BlogConstants.PRIVACY_PUBLIC);
        if (userId != null) {
            hql += " or b.ownerId = :userId or e.ownerId = :userId";
            parameters.put("userId", userId);
        }
        if (hasValues(readLocations)) {
            hql += " or (e.privacySetting = :privacyGroup and b.location in (:readLocations))";
            parameters.put("privacyGroup", BlogConstants.PRIVACY_GROUP);
            parameters.put("readLocations", Arrays.asList(readLocations));
        }
        if (hasValues(readAnyLocations)) {
            hql += " or (e.privacySetting = :privacyGroupLeader and b.location in (:readAnyLocations))";
            parameters.put("privacyGroupLeader", BlogConstants.PRIVACY_GROUP_LEADER);
            parameters.put("readAnyLocations", Arrays.asList(readAnyLocations));
        }
        return hql + ")";
    }

    private <T> SelectionQuery<T> orderedQuery(String hql, Class<T> type, String alias, String sortProperty, boolean ascending) {
        if (sortProperty != null && !sortProperty.isEmpty()) {
            String attribute = sessionFactory.getMetamodel().entity(type).getAttribute(sortProperty).getName();
            hql += " order by " + alias + "." + attribute + (ascending ? " asc" : " desc");
        }
        return session().createSelectionQuery(hql, type);
    }

    private static <T> List<T> page(SelectionQuery<T> query, int start, int limit) {
        if (start > 0) {
            query.setFirstResult(start);
        }
        if (limit > 0) {
            query.setMaxResults(limit);
        }
        return query.getResultList();
    }

    private static boolean hasValues(String[] values) {
        return values != null && values.length > 0;
    }

    private Session session() {
        return sessionFactory.getCurrentSession();
    }
}

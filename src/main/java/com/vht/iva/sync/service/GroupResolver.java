package com.vht.iva.sync.service;

import com.vht.iva.sync.model.Group;
import com.vht.iva.sync.repository.GroupRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class GroupResolver {

    private final GroupRepository groupRepository;

    /**
     * Returns the given rootGroupId plus the IDs of all its descendants.
     *
     * Because each group stores the full ancestor chain in ancestorIds,
     * a single query { ancestorIds: rootGroupId } finds every descendant at any depth.
     */
    public List<String> resolveWithDescendants(String rootGroupId) {
        List<String> ids = new ArrayList<>();
        ids.add(rootGroupId);
        groupRepository.findByAncestorIdsContaining(rootGroupId)
                .stream()
                .map(Group::getId)
                .forEach(ids::add);
        return ids;
    }
}

package com.vht.iva.sync.service;

import com.vht.iva.sync.model.Employee;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class EmployeePageReader {

    private final MongoTemplate mongoTemplate;

    private static final int PAGE_SIZE = 10;

    public List<Employee> nextPage(List<String> groupIds, String departmentId, String lastId) {
        Criteria criteria = groupIds.size() == 1
                ? Criteria.where("groupId").is(groupIds.get(0))
                : Criteria.where("groupId").in(groupIds);

        if (departmentId != null && !departmentId.isBlank()) {
            criteria = criteria.and("department").is(departmentId);
        }

        if (lastId != null) {
            criteria = criteria.and("_id").gt(lastId);
        }

        Query query = new Query(criteria)
                .with(Sort.by(Sort.Direction.ASC, "_id"))
                .limit(PAGE_SIZE);

        return mongoTemplate.find(query, Employee.class);
    }
}

package com.vht.iva.sync.service;

import com.vht.iva.sync.model.Employee;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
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

    /**
     * Returns the next page of employees using keyset pagination on _id.
     * Index required: { groupId: 1, _id: 1 }
     *
     * @param lastId null for the first page, otherwise the _id of the last employee from the previous page
     */
    public List<Employee> nextPage(String groupId, String departmentId, String lastId) {
        Criteria criteria = Criteria.where("groupId").is(groupId);

        if (departmentId != null && !departmentId.isBlank()) {
            criteria = criteria.and("departmentId").is(departmentId);
        }
        if (lastId != null) {
            criteria = criteria.and("_id").gt(new ObjectId(lastId));
        }

        Query query = new Query(criteria)
                .with(Sort.by(Sort.Direction.ASC, "_id"))
                .limit(PAGE_SIZE);

        return mongoTemplate.find(query, Employee.class);
    }
}

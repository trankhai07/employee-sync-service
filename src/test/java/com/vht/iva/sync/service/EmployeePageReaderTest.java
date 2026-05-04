package com.vht.iva.sync.service;

import com.vht.iva.sync.model.Employee;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmployeePageReaderTest {

    @Mock
    private MongoTemplate mongoTemplate;

    @InjectMocks
    private EmployeePageReader reader;

    private static final String GROUP_ID = "g1";
    private static final String DEPT_ID = "d1";

    @Test
    void nextPage_firstPage_returnsResults() {
        Employee emp = new Employee();
        emp.setId("abc");
        when(mongoTemplate.find(any(Query.class), eq(Employee.class))).thenReturn(List.of(emp));

        List<Employee> result = reader.nextPage(List.of(GROUP_ID), DEPT_ID, null);

        assertThat(result).hasSize(1);
    }

    @Test
    void nextPage_emptyPage_returnsEmpty() {
        when(mongoTemplate.find(any(Query.class), eq(Employee.class))).thenReturn(List.of());

        List<Employee> result = reader.nextPage(List.of(GROUP_ID), DEPT_ID, null);

        assertThat(result).isEmpty();
    }

    @Test
    void nextPage_withLastId_includesIdConstraint() {
        String lastId = new ObjectId().toHexString();
        when(mongoTemplate.find(any(Query.class), eq(Employee.class))).thenReturn(List.of());

        reader.nextPage(List.of(GROUP_ID), DEPT_ID, lastId);

        ArgumentCaptor<Query> queryCaptor = ArgumentCaptor.forClass(Query.class);
        verify(mongoTemplate).find(queryCaptor.capture(), eq(Employee.class));

        String queryString = queryCaptor.getValue().getQueryObject().toJson();
        assertThat(queryString).contains("groupId");
        assertThat(queryString).contains("_id");
    }

    @Test
    void nextPage_nullDepartmentId_doesNotFilterByDepartment() {
        when(mongoTemplate.find(any(Query.class), eq(Employee.class))).thenReturn(List.of());

        reader.nextPage(List.of(GROUP_ID), null, null);

        ArgumentCaptor<Query> queryCaptor = ArgumentCaptor.forClass(Query.class);
        verify(mongoTemplate).find(queryCaptor.capture(), eq(Employee.class));

        String queryString = queryCaptor.getValue().getQueryObject().toJson();
        assertThat(queryString).contains("groupId");
        assertThat(queryString).doesNotContain("departmentId");
    }

    @Test
    void nextPage_blankDepartmentId_doesNotFilterByDepartment() {
        when(mongoTemplate.find(any(Query.class), eq(Employee.class))).thenReturn(List.of());

        reader.nextPage(List.of(GROUP_ID), "  ", null);

        ArgumentCaptor<Query> queryCaptor = ArgumentCaptor.forClass(Query.class);
        verify(mongoTemplate).find(queryCaptor.capture(), eq(Employee.class));

        String queryString = queryCaptor.getValue().getQueryObject().toJson();
        assertThat(queryString).doesNotContain("departmentId");
    }

    @Test
    void nextPage_withDepartmentId_filtersOnDepartment() {
        when(mongoTemplate.find(any(Query.class), eq(Employee.class))).thenReturn(List.of());

        reader.nextPage(List.of(GROUP_ID), DEPT_ID, null);

        ArgumentCaptor<Query> queryCaptor = ArgumentCaptor.forClass(Query.class);
        verify(mongoTemplate).find(queryCaptor.capture(), eq(Employee.class));

        String queryString = queryCaptor.getValue().getQueryObject().toJson();
        assertThat(queryString).contains("departmentId");
        assertThat(queryString).contains(DEPT_ID);
    }
}

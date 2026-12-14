package com.bundle.orbit.admin;

import com.bundle.orbit.admin.levels.AdminStandbyLevelService;
import com.bundle.orbit.admin.levels.CreateStandbyRequest;
import com.bundle.orbit.level.LevelDocument;
import com.bundle.orbit.level.LevelPayload;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class AdminStandbyLevelServiceTest {
    private static final String TEST_DATABASE = "orbit_standby_test_"
            + UUID.randomUUID().toString().replace("-", "");

    @DynamicPropertySource
    static void mongoProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.mongodb.uri",
                () -> "mongodb://127.0.0.1:27019/" + TEST_DATABASE
                        + "?replicaSet=rsOrbit&directConnection=true");
    }

    @Autowired
    private AdminStandbyLevelService service;
    @Autowired
    private MongoTemplate mongo;

    @AfterEach
    void cleanIsolatedTestDatabase() {
        mongo.getDb().drop();
    }

    @Test
    void createsApprovesAndDeletesSpareWithoutPublishingIt() {
        LevelDocument draft = service.create(request());
        assertNotNull(draft.id());
        assertEquals(LevelDocument.Status.DRAFT, draft.status());
        assertEquals(List.of("MASA", "KALE"), draft.usedWords());
        assertEquals(1, service.list("tr", 0, 20).total());

        LevelDocument approved = service.approve(draft.id());
        assertEquals(LevelDocument.Status.APPROVED, approved.status());
        assertEquals(null, approved.date());
        assertEquals("admin-panel", approved.approvedBy());

        service.delete(draft.id());
        assertEquals(0, service.list("tr", 0, 20).total());
    }

    private CreateStandbyRequest request() {
        return new CreateStandbyRequest("tr", 1, "plus", 4, 4,
                List.of(new LevelPayload.Cell(0, 1, 0),
                        new LevelPayload.Cell(1, 0, 1),
                        new LevelPayload.Cell(2, 1, 1),
                        new LevelPayload.Cell(3, 2, 1),
                        new LevelPayload.Cell(4, 3, 1),
                        new LevelPayload.Cell(5, 1, 2),
                        new LevelPayload.Cell(6, 1, 3)),
                List.of(new LevelPayload.Word(0, LevelPayload.Direction.V,
                                List.of(0, 2, 5, 6)),
                        new LevelPayload.Word(1, LevelPayload.Direction.H,
                                List.of(1, 2, 3, 4))),
                List.of("M", "K", "A", "L", "E", "S", "A"),
                List.of("A", "E", "A", "S", "K", "L", "M"),
                3, 8, new LevelDocument.Difficulty(3, 7, 1.0, 0, 0),
                "test", 42L, null);
    }
}

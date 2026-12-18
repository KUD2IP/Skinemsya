package skinemsya.vse.ru.app;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static skinemsya.vse.ru.app.testsupport.IntegrationTestSupport.authenticate;
import static skinemsya.vse.ru.app.testsupport.IntegrationTestSupport.fetchUserId;
import static skinemsya.vse.ru.app.testsupport.IntegrationTestSupport.readJsonNumberField;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class CompositeSelectionFlowIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("skinemsya")
            .withUsername("skinemsya")
            .withPassword("skinemsya");

    @DynamicPropertySource
    static void configureDatasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    private MockMvc mockMvc;

    @Test
    void shouldCreateFixedDirectDebtsForDifferentPayersWithoutWaitingForOthers() throws Exception {
        var sergey = createUser(510_001L, "Sergey", "sergey510");
        var dmitry = createUser(510_002L, "Dmitry", "dmitry510");
        var alexey = createUser(510_003L, "Alexey", "alexey510");
        var ivan = createUser(510_004L, "Ivan", "ivan510");

        long groupId = createGroup(sergey);
        addMember(groupId, sergey, dmitry);
        addMember(groupId, sergey, alexey);
        addMember(groupId, sergey, ivan);
        long eventId = createEvent(groupId, sergey);
        join(eventId, dmitry);
        join(eventId, alexey);
        join(eventId, ivan);

        addSharedPosition(eventId, sergey, "Bowling", 400_000L, sergey);
        addSharedPosition(eventId, sergey, "Food", 300_000L, dmitry);
        addSharedPosition(eventId, sergey, "Tips", 30_000L, alexey);
        addSharedPosition(eventId, sergey, "Second cafe", 200_000L, dmitry);
        mockMvc.perform(post("/api/v1/events/" + eventId + "/send-to-distribution")
                        .header("Authorization", "Bearer " + sergey.token()))
                .andExpect(status().isOk());

        completeSelection(eventId, ivan);

        mockMvc.perform(get("/api/v1/events/" + eventId).header("Authorization", "Bearer " + ivan.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISTRIBUTION"));
        assertDebtCount(eventId, ivan, 3);
        assertIvanDebts(eventId, ivan, sergey, dmitry, alexey);

        completeSelection(eventId, dmitry);
        completeSelection(eventId, sergey);
        completeSelection(eventId, alexey);

        mockMvc.perform(get("/api/v1/events/" + eventId).header("Authorization", "Bearer " + sergey.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CALCULATED"));
        assertDebtCount(eventId, sergey, 9);
        assertIvanDebts(eventId, ivan, sergey, dmitry, alexey);
        assertDebt(eventId, dmitry, dmitry, sergey, 100_000L);
        assertDebt(eventId, dmitry, dmitry, alexey, 7_500L);
        assertDebt(eventId, sergey, sergey, dmitry, 125_000L);
        assertDebt(eventId, sergey, sergey, alexey, 7_500L);
        assertDebt(eventId, alexey, alexey, sergey, 100_000L);
        assertDebt(eventId, alexey, alexey, dmitry, 125_000L);

        completeSelection(eventId, ivan);
        assertDebtCount(eventId, ivan, 9);
        assertIvanDebts(eventId, ivan, sergey, dmitry, alexey);
    }

    private TestUser createUser(long telegramId, String firstName, String username) throws Exception {
        var token = authenticate(mockMvc, telegramId, firstName, username);
        long id = fetchUserId(mockMvc, token);
        mockMvc.perform(put("/api/v1/users/me/profile")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentDetails\":\"Card 4242\"}"))
                .andExpect(status().isOk());
        return new TestUser(id, token, username);
    }

    private long createGroup(TestUser owner) throws Exception {
        var response = mockMvc.perform(post("/api/v1/groups/standalone")
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Bowling evening\"}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return Long.parseLong(readJsonNumberField(response, "id"));
    }

    private void addMember(long groupId, TestUser owner, TestUser member) throws Exception {
        mockMvc.perform(post("/api/v1/groups/" + groupId + "/members")
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"telegramUsername\":\"" + member.username() + "\"}"))
                .andExpect(status().isCreated());
    }

    private long createEvent(long groupId, TestUser payer) throws Exception {
        var response = mockMvc.perform(post("/api/v1/groups/" + groupId + "/events")
                        .header("Authorization", "Bearer " + payer.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Bowling and cafes\",\"payerId\":" + payer.id()
                                + ",\"expectedParticipantCount\":4}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        long eventId = Long.parseLong(readJsonNumberField(response, "id"));
        mockMvc.perform(put("/api/v1/events/" + eventId + "/composite")
                        .header("Authorization", "Bearer " + payer.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"composite\":true}"))
                .andExpect(status().isOk());
        return eventId;
    }

    private void join(long eventId, TestUser user) throws Exception {
        mockMvc.perform(post("/api/v1/events/" + eventId + "/join").header("Authorization", "Bearer " + user.token()))
                .andExpect(status().isOk());
    }

    private void addSharedPosition(long eventId, TestUser creator, String name, long amount, TestUser payer)
            throws Exception {
        var response = mockMvc.perform(post("/api/v1/events/" + eventId + "/positions")
                        .header("Authorization", "Bearer " + creator.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"quantity\":1,\"totalPriceKopecks\":" + amount
                                + ",\"payerId\":" + payer.id() + "}"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        long positionId = Long.parseLong(readJsonNumberField(response, "id"));
        mockMvc.perform(post("/api/v1/positions/" + positionId + "/mark-shared")
                        .header("Authorization", "Bearer " + creator.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"forAll\":true}"))
                .andExpect(status().isOk());
    }

    private void completeSelection(long eventId, TestUser user) throws Exception {
        mockMvc.perform(post("/api/v1/events/" + eventId + "/complete-selection")
                        .header("Authorization", "Bearer " + user.token()))
                .andExpect(status().isNoContent());
    }

    private void assertIvanDebts(long eventId, TestUser ivan, TestUser sergey, TestUser dmitry, TestUser alexey)
            throws Exception {
        assertDebt(eventId, ivan, ivan, sergey, 100_000L);
        assertDebt(eventId, ivan, ivan, dmitry, 125_000L);
        assertDebt(eventId, ivan, ivan, alexey, 7_500L);
    }

    private void assertDebtCount(long eventId, TestUser viewer, int count) throws Exception {
        mockMvc.perform(get("/api/v1/events/" + eventId + "/debts").header("Authorization", "Bearer " + viewer.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(count));
    }

    private void assertDebt(long eventId, TestUser viewer, TestUser debtor, TestUser creditor, long amount)
            throws Exception {
        mockMvc.perform(get("/api/v1/events/" + eventId + "/debts").header("Authorization", "Bearer " + viewer.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.debtorId == " + debtor.id() + " && @.creditorId == " + creditor.id()
                                + ")].amountKopecks")
                        .value(contains((int) amount)));
    }

    private record TestUser(long id, String token, String username) {}
}

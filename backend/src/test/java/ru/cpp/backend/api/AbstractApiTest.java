package ru.cpp.backend.api;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.time.LocalDate;

import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Общая основа для тестов, которые ходят в API.
 *
 * @SpringBootTest         поднимает ВЕСЬ контекст приложения (как php artisan serve, но без сети)
 * @AutoConfigureMockMvc   даёт MockMvc: он "отправляет" HTTP-запросы прямо в контроллеры,
 *                         проходя через все фильтры Spring Security, как настоящий запрос
 * @ActiveProfiles("test") подключает application-test.properties (база cpp_test)
 *
 * Контекст создаётся один раз и переиспользуется всеми тестовыми классами (кэш контекста),
 * поэтому второй и следующие классы стартуют быстро.
 *
 * Хелперы называются getAs/postAs, а не get/post: метод с именем get "заслонил бы"
 * статический импорт MockMvcRequestBuilders.get в наследниках.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class AbstractApiTest {

    protected static final String PASSWORD = "Demo123!";

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Value("${spring.datasource.url}")
    private String dbUrl;

    /**
     * Выполняется перед КАЖДЫМ тестом (методы базового класса JUnit запускает раньше методов наследника).
     * Порядок DELETE важен из-за внешних ключей: сначала зависимые таблицы, потом batch.
     * Роли, птичники и нормативы роста остаются.
     */
    @BeforeEach
    protected void cleanDatabase() {
        // Предохранитель: никогда не чистим рабочую базу.
        if (!dbUrl.contains("cpp_test")) {
            throw new IllegalStateException(
                    "Тесты запущены не на тестовой БД: " + dbUrl + ". Проверь @ActiveProfiles(\"test\")");
        }
        jdbc.execute("DELETE FROM slaughter_result");
        jdbc.execute("DELETE FROM vet_treatment");
        jdbc.execute("DELETE FROM control_weighing");
        jdbc.execute("DELETE FROM incident");
        jdbc.execute("DELETE FROM indicator");
        jdbc.execute("DELETE FROM batch");

        // Пользователи, созданные тестами (логины начинаются с "autotest"), удаляем.
        // Партии уже удалены, поэтому ссылок на этих пользователей нет.
        jdbc.execute("DELETE FROM app_user WHERE login LIKE 'autotest%'");
        // Демо-пользователей возвращаем в активное состояние (petrov остаётся деактивированным).
        jdbc.execute("UPDATE app_user SET is_active = true "
                + "WHERE login IN ('tech','vet','otk','boss','admin')");
    }

    // ---------- вход ----------

    /** Запрос входа без проверки результата (для тестов неверного пароля). */
    protected ResultActions tryLogin(String login, String password) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post("/api/auth/login")
                .contentType(APPLICATION_JSON)
                .content("{\"login\":\"" + login + "\",\"password\":\"" + password + "\"}"));
    }

    /**
     * Реальный вход. Возвращает сессию (аналог cookie JSESSIONID), которую нужно передавать
     * в следующие запросы. Это наш аналог actingAs() из Laravel, только честный:
     * проходит проверку пароля и фильтры.
     */
    protected MockHttpSession loginWith(String login, String password) throws Exception {
        MvcResult result = tryLogin(login, password).andExpect(status().isOk()).andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    protected MockHttpSession login(String login) throws Exception {
        return loginWith(login, PASSWORD);
    }

    // ---------- отправка запросов ----------

    /** session == null означает "аноним, без входа". */
    protected ResultActions getAs(MockHttpSession session, String url) throws Exception {
        return mvc.perform(withSession(MockMvcRequestBuilders.get(url), session));
    }

    /** POST без тела (advance, deactivate и т.п.). */
    protected ResultActions postAs(MockHttpSession session, String url) throws Exception {
        return mvc.perform(withSession(MockMvcRequestBuilders.post(url), session));
    }

    protected ResultActions postJson(MockHttpSession session, String url, String json) throws Exception {
        return mvc.perform(withSession(MockMvcRequestBuilders.post(url), session)
                .contentType(APPLICATION_JSON).characterEncoding("UTF-8").content(json));
    }

    protected ResultActions deleteAs(MockHttpSession session, String url) throws Exception {
        return mvc.perform(withSession(MockMvcRequestBuilders.delete(url), session));
    }

    private MockHttpServletRequestBuilder withSession(MockHttpServletRequestBuilder b, MockHttpSession s) {
        return s == null ? b : b.session(s);
    }

    // ---------- данные ----------

    /**
     * Создаёт партию напрямую в БД (быстро и независимо от формата API).
     * ageDays - сколько дней назад была посадка. Кросс Ross 308, 20000 голов, плановая масса 2400 г.
     * Возвращает batch_id.
     */
    protected int createBatch(String number, String status, int ageDays) {
        Integer houseId = jdbc.queryForObject("SELECT min(house_id) FROM poultry_house", Integer.class);
        Integer userId = jdbc.queryForObject("SELECT min(user_id) FROM app_user", Integer.class);
        LocalDate planting = LocalDate.now().minusDays(ageDays);
        return jdbc.queryForObject("""
                INSERT INTO batch (batch_number, house_id, planting_date, initial_count, source_supplier,
                                   cross_breed, planned_weight, planned_slaughter_date, status, created_by)
                VALUES (?, ?, ?, 20000, 'Тестовый поставщик', 'Ross 308', 2400, ?, ?, ?)
                RETURNING batch_id
                """, Integer.class, number, houseId, planting, planting.plusDays(42), status, userId);
    }

    protected String statusOf(int batchId) {
        return jdbc.queryForObject("SELECT status FROM batch WHERE batch_id = ?", String.class, batchId);
    }

    /** Выполняет SQL, который возвращает одно целое число (count, id и т.п.). */
    protected int queryInt(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }
}
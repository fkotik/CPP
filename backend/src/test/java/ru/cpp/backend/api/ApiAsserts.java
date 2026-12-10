package ru.cpp.backend.api;

import com.jayway.jsonpath.JsonPath;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultMatcher;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Мелкие общие помощники для тестов. Статические методы, объект создавать не нужно.
 * (Аналог своего trait/хелпера с assertions в PHPUnit.)
 */
public final class ApiAsserts {

    private ApiAsserts() {
    }

    /**
     * "Код ответа один из перечисленных". Нужен там, где правило есть, но мы не знаем,
     * как именно сервис его выражает (409 или 422). Главное, что НЕ 500 и НЕ 2xx.
     * При падении печатает фактический код и тело ответа.
     */
    public static ResultMatcher statusIn(int... allowed) {
        return result -> {
            int actual = result.getResponse().getStatus();
            boolean ok = Arrays.stream(allowed).anyMatch(a -> a == actual);
            System.out.println("[statusIn] " + result.getRequest().getMethod() + " "
                    + result.getRequest().getRequestURI() + " -> " + actual + " "
                    + result.getResponse().getContentAsString(StandardCharsets.UTF_8));
            assertThat(ok)
                    .as("Ожидался один из кодов %s, получен %d. Тело: %s",
                            Arrays.toString(allowed), actual,
                            result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                    .isTrue();
        };
    }

    /** Достаёт значение из JSON-ответа по пути вида "$.id" или "$.rows[0].fcr". */
    public static Object read(MvcResult r, String path) throws Exception {
        return JsonPath.read(r.getResponse().getContentAsString(StandardCharsets.UTF_8), path);
    }

    /** id созданной сущности из ответа 201. */
    public static int idOf(MvcResult r) throws Exception {
        return ((Number) read(r, "$.id")).intValue();
    }

    /**
     * Сравнение числа из JSON с ожидаемым с допуском 0.02.
     * Почему не просто .value(95.0): сервер может отдать 95, 95.0 или 95.00 - это разные
     * типы после разбора JSON. Через BigDecimal с допуском такие различия не мешают.
     */
    public static void assertNum(MvcResult r, String path, String expected) throws Exception {
        Object v = read(r, path);
        assertThat(v).as("Поле %s отсутствует или равно null", path).isNotNull();
        assertThat(new BigDecimal(v.toString()))
                .as("Поле %s", path)
                .isCloseTo(new BigDecimal(expected), within(new BigDecimal("0.02")));
    }
}
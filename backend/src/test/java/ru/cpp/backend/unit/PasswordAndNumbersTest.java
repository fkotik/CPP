package ru.cpp.backend.unit;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class PasswordAndNumbersTest {

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    @Test
    void bcrypt_samePasswordGivesDifferentHashes_butBothMatch() {
        String h1 = encoder.encode("Demo123!");
        String h2 = encoder.encode("Demo123!");

        assertThat(h1).isNotEqualTo(h2);          // у каждого хеша своя случайная соль
        assertThat(h1).startsWith("$2");          // формат BCrypt
        assertThat(encoder.matches("Demo123!", h1)).isTrue();
        assertThat(encoder.matches("Demo123!", h2)).isTrue();
        assertThat(encoder.matches("wrong", h1)).isFalse();
    }

    @Test
    void bigDecimal_equalsIsStrictAboutScale_compareToIsNot() {
        BigDecimal a = new BigDecimal("2.0");
        BigDecimal b = new BigDecimal("2.00");

        assertThat(a.equals(b)).isFalse();        // разный масштаб (число знаков после запятой)
        assertThat(a.compareTo(b)).isZero();      // по значению они равны
        assertThat(a).isEqualByComparingTo(b);    // AssertJ-вариант сравнения через compareTo
    }
}
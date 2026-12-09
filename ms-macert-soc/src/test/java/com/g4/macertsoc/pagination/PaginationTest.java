package com.g4.macertsoc.pagination;

import com.g4.macertsoc.erreur.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaginationTest {

    @Test
    void valeursParDefaut() {
        PageRequest p = Pagination.requete(null, null);
        assertThat(p.getPageNumber()).isZero();
        assertThat(p.getPageSize()).isEqualTo(20);
    }

    @Test
    void bornesControlees() {
        assertThatThrownBy(() -> Pagination.requete(0, 101)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> Pagination.requete(-1, 10)).isInstanceOf(ApiException.class);
        assertThat(Pagination.requete(3, 100).getPageSize()).isEqualTo(100);
    }

    @Test
    void conversionDesElements() {
        var page = new PageImpl<>(List.of(1, 2), PageRequest.of(1, 2), 5);
        PageReponse<String> r = PageReponse.de(page, i -> "n" + i);
        assertThat(r.content()).containsExactly("n1", "n2");
        assertThat(r.page()).isEqualTo(1);
        assertThat(r.size()).isEqualTo(2);
        assertThat(r.total()).isEqualTo(5);
    }
}

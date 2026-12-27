package com.devpedrogo.aimoviesearcher;

import org.junit.jupiter.api.DisplayName;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
		"tmdb.api.token=test-token",
		"spring.ai.google.genai.api-key=test-key"
})
class AimoviesearcherApplicationTests {

	@Test
	@DisplayName("O contexto da aplicação inicia")
	void contextLoads() {
	}

}

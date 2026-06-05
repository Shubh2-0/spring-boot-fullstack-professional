package com.example.demo;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
@Disabled("Requires a running database instance on localhost:5432")
class DemoApplicationTests {

	@Test
	void contextLoads() {
	}

}

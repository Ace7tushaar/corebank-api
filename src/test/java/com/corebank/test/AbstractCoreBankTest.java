package com.corebank.test;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
@Import(SharedTestConfiguration.class)
public abstract class AbstractCoreBankTest {
}

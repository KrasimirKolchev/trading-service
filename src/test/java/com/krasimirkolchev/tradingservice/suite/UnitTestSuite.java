package com.krasimirkolchev.tradingservice.suite;

import org.junit.platform.suite.api.ExcludeTags;
import org.junit.platform.suite.api.SelectPackages;
import org.junit.platform.suite.api.Suite;
import org.junit.platform.suite.api.SuiteDisplayName;

/**
 * Every test that is NOT tagged "integration": no Spring context, no Docker, runs in seconds.
 * Run it from the IDE; Maven (Surefire) selects the same tests with excludedGroups=integration.
 */
@Suite
@SuiteDisplayName("Trading Service - Unit Tests")
@SelectPackages("com.krasimirkolchev.tradingservice")
@ExcludeTags("integration")
public class UnitTestSuite {
}
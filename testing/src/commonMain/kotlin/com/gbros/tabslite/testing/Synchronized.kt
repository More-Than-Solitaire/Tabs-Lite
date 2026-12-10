package com.gbros.tabslite.testing

/**
 * `@Synchronized` on the JVM, where the fakes are called from several threads (Room's and the
 * test's); nothing on other platforms
 */
@OptIn(ExperimentalMultiplatform::class)
@OptionalExpectation
@Target(AnnotationTarget.FUNCTION)
expect annotation class Synchronized()

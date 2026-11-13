package com.miniGaj.com;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Module boundaries of the modular monolith (docs/ARCHITECTURE.md section 2). A
 * violation fails the build, so the modules stay separable into services later.
 * <pre>
 *   business (property, listing, booking, payment, care, portfolio, rewards)
 *        -> party, files, notification -> iam, common
 * </pre>
 */
class ArchitectureTest {

	private static final String ROOT = "com.miniGaj.com.";
	private static final String[] BUSINESS = { ROOT + "plot..", ROOT + "property..", ROOT + "listing..",
			ROOT + "booking..", ROOT + "payment..", ROOT + "care..", ROOT + "portfolio..", ROOT + "rewards.." };

	private static JavaClasses classes;

	@BeforeAll
	static void importClasses() {
		classes = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
				.importPackages("com.miniGaj.com");
	}

	@Test
	void iamDependsOnNoBusinessModule() {
		ArchRule rule = noClasses().that().resideInAPackage(ROOT + "iam..")
				.should().dependOnClassesThat().resideInAnyPackage(concat(BUSINESS, ROOT + "party..", ROOT + "files..",
						ROOT + "notification.."))
				.because("identity is the foundation: other modules use it, never the other way round");
		rule.check(classes);
	}

	@Test
	void partyDependsOnNoBusinessModule() {
		noClasses().that().resideInAPackage(ROOT + "party..")
				.should().dependOnClassesThat().resideInAnyPackage(BUSINESS)
				.because("people (customers, agents) exist before and without any sale")
				.check(classes);
	}

	@Test
	void platformModulesDependOnNoBusinessModule() {
		noClasses().that().resideInAnyPackage(ROOT + "files..", ROOT + "notification..", ROOT + "common..")
				.should().dependOnClassesThat().resideInAnyPackage(BUSINESS)
				.check(classes);
	}

	@Test
	void businessModulesHaveNoCycles() {
		slices().matching(ROOT + "(property|listing|booking|payment|care|portfolio|rewards)..")
				.should().beFreeOfCycles()
				.allowEmptyShould(true)
				.check(classes);
	}

	private static String[] concat(String[] base, String... more) {
		String[] all = new String[base.length + more.length];
		System.arraycopy(base, 0, all, 0, base.length);
		System.arraycopy(more, 0, all, base.length, more.length);
		return all;
	}
}

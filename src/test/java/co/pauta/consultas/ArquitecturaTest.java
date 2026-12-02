package co.pauta.consultas;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/** El dominio y la aplicación no conocen Spring ni el SDK de la IA: cambiar de proveedor no los toca. */
@AnalyzeClasses(packages = "co.pauta.consultas", importOptions = ImportOption.DoNotIncludeTests.class)
class ArquitecturaTest {

    @ArchTest
    static final ArchRule dominio_puro = noClasses().that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "com.anthropic..",
                    "com.fasterxml..", "..application..", "..infrastructure..", "..web..").allowEmptyShould(true);

    @ArchTest
    static final ArchRule aplicacion_sin_frameworks = noClasses().that().resideInAPackage("..application..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "com.anthropic..",
                    "..infrastructure..", "..web..").allowEmptyShould(true);
}

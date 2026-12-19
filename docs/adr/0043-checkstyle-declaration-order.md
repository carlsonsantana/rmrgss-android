# 0043. Checkstyle declaration order

- Status: accepted
- Date: 2026-12-19

## Context and Problem Statement

ADR 0041 made the stock Sun rules fail every build. Those rules don't say in which order a class
declares its members. Our classes mixed orders: `GamepadEditor` and `TouchGamepadView` began with
their nested listener interface, `KeyInjector` declared its instance fields after a static method,
and `GamepadConfig` had its fields and constructor after its static helpers. A reader can't know
where to look for a field or a callback type.

## Decision Drivers

- Keep the order checked, not just documented, as with the rest of the style (ADR 0041).
- Use checks Checkstyle already has. No custom check and no new tool.
- No suppressions (ADR 0041): the code must comply.

## Considered Options

- **Checkstyle's ordering checks** (`DeclarationOrder`, `InnerTypeLast`,
  `OverloadMethodsDeclarationOrder`, `ConstructorsDeclarationGrouping`).
- An IDE's arrangement rules (e.g. IntelliJ's): not checked by the build.
- A custom Checkstyle check for a finer order (e.g. public methods first): more code to maintain.

## Decision Outcome

Chosen option: Checkstyle's four ordering checks, added to `config/checkstyle/checkstyle.xml` as
an `rmrgss` block, with default properties.

- **`DeclarationOrder`:** static variables, then instance variables, then constructors, then
  methods. Within each group of variables: `public`, `protected`, package-private, `private`.
- **`InnerTypeLast`:** nested classes, interfaces, enums and records come after every field,
  initializer, constructor and method.
- **`OverloadMethodsDeclarationOrder`:** overloads of one name sit next to each other.
- **`ConstructorsDeclarationGrouping`:** all constructors sit together.

The first run reported 158 violations in 4 files. The code was reordered, with no behaviour
change:

- `GamepadEditor.Host` and `TouchGamepadView.Listener` moved to the end of their classes.
- `GamepadConfig`: the package-private `KEY_CHOICES` moved before the private constants; the
  instance fields and the constructor moved before the static helper methods.
- `KeyInjector`: the instance fields moved before the static `send` method.

### Consequences

- Good: every class reads in the same order: constants, state, constructors, behaviour, nested
  types.
- Bad: a static helper method must follow the constructors, even when it is only used by a
  static field's initializer above it.
- Note: the checks are not part of `sun_checks.xml`. When bumping Checkstyle, re-apply this block
  with the other `rmrgss` blocks (ADR 0041).

## More Information

Verified on 2026-12-19: `./gradlew :app:checkstyle` reports 0 violations, and
`./gradlew assembleDebug -Prpg.abis=x86_64` (Checkstyle + Lint) succeeds.

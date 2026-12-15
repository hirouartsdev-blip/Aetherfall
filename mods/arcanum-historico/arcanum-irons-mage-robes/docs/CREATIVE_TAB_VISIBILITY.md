# Creative-tab robe visibility fix

The installed Arcanum 0.4.3 jar was verified against SHA-256
`9CA082A36B2893ECF734F2E80B83930F46F394541AA4BE10695C7C3E80090F8F`.
It contains the robe registrations and translation/model resources. The user's
in-game report is that the Arcanum tab still shows only its grimoire. The jar's
tab generator emits that grimoire and then searches `BuiltInRegistries.ITEM`
for registered items by runtime class. The robe client class in that jar no
longer registers a second creative-tab listener, so the earlier duplicate-entry
fix is already present.

`CREATIVE_TAB_EXPLICIT_HOLDERS.patch` changes only the host tab generator to
enumerate `MageRobesItems.all()` directly. This avoids relying on a global
registry scan during creative-tab population and retains all 60 robe entries.
With the grimoire, the expected tab contents are 61 item stacks. This is the
source-level fix; an in-game check after the integrator's next build is still
needed to confirm the user's screen.

From the integration repository root, review/apply the patch with:

```powershell
git apply --check "<path-to-arcanum-irons-mage-robes>/docs/CREATIVE_TAB_EXPLICIT_HOLDERS.patch"
git apply "<path-to-arcanum-irons-mage-robes>/docs/CREATIVE_TAB_EXPLICIT_HOLDERS.patch"
```

This patch is for `src/main/java/dev/arcanum/irons/item/ArcanumItems.java` in
the host integration source. It is not part of the robes module API, must be
applied by the integration owner, and does not modify an installed jar/profile.

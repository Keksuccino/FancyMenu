package de.keksuccino.fancymenu.customization.requirement.requirements;

import de.keksuccino.fancymenu.customization.requirement.internal.RequirementContainer;
import de.keksuccino.fancymenu.customization.requirement.internal.RequirementInstance;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OncePerSessionRequirementTest {

    @Test
    void eachRequirementInstanceIsAdmittedIndependently() {
        OncePerSessionRequirement requirement = new OncePerSessionRequirement();
        RequirementContainer parent = new RequirementContainer();
        RequirementInstance first = new RequirementInstance(requirement, null, RequirementInstance.RequirementMode.IF, parent);
        RequirementInstance second = new RequirementInstance(requirement, null, RequirementInstance.RequirementMode.IF, parent);

        assertNotEquals(first.instanceIdentifier, second.instanceIdentifier);
        requirement.setCurrentInstance(first);
        assertTrue(requirement.isRequirementMet(null));
        assertFalse(requirement.isRequirementMet(null));
        requirement.setCurrentInstance(second);
        assertTrue(requirement.isRequirementMet(null));
        assertFalse(requirement.isRequirementMet(null));
    }

}

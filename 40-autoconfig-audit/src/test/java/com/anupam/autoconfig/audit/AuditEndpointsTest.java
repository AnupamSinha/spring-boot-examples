package com.anupam.autoconfig.audit;

import com.anupam.autoconfig.audit.BeanInventoryService.Category;
import com.anupam.autoconfig.audit.BeanInventoryService.Group;
import com.anupam.autoconfig.audit.BeanInventoryService.Inventory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.autoconfigure.mail.MailSenderAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests the audit services and the custom actuator endpoints against the full application context.
 *
 * @author Anupam
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuditEndpointsTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AutoConfigAuditService auditService;

    @Autowired
    private BeanInventoryService inventoryService;

    /** The summary has positive and negative matches and mail shows up as a positive match. */
    @Test
    void shouldSummarizeConditionsReport() {
        AutoConfigAuditService.AuditSummary summary = auditService.summarize(5);

        assertThat(summary.positiveMatchCount()).isPositive().isEqualTo(summary.positiveMatches().size());
        assertThat(summary.negativeMatchCount()).isPositive().isEqualTo(summary.negativeMatches().size());
        assertThat(summary.positiveMatches()).contains(MailSenderAutoConfiguration.class.getName());
        assertThat(summary.beanDefinitionCount()).isPositive();
        assertThat(summary.beansByPackage()).hasSizeLessThanOrEqualTo(5);
        assertThat(java.util.List.copyOf(summary.beansByPackage().values()))
                .isSortedAccordingTo(java.util.Comparator.reverseOrder());
    }

    /** Counting by package does not create beans: every counted definition is still there afterwards. */
    @Test
    void shouldCountAllDefinitionsByPackage() {
        long counted = auditService.beansByPackage(Integer.MAX_VALUE).values().stream().mapToLong(Long::longValue).sum();

        assertThat(counted).isEqualTo(auditService.summarize(1).beanDefinitionCount());
    }

    /** Application beans, Boot auto-configuration beans and the custom auto-configuration bean are told apart. */
    @Test
    void shouldClassifyBeansByDefiningClass() {
        Inventory inventory = inventoryService.inventory();

        assertThat(inventory.totals().get(Category.APPLICATION)).isPositive();
        assertThat(inventory.totals().get(Category.AUTO_CONFIGURATION)).isPositive();
        assertThat(inventory.totals().values().stream().mapToInt(Integer::intValue).sum())
                .isEqualTo(inventory.groups().stream().mapToInt(Group::beanCount).sum());

        Group controller = group(inventory, "com.anupam.autoconfig.product.ProductController");
        assertThat(controller.category()).isEqualTo(Category.APPLICATION);
        assertThat(controller.beanNames()).contains("productController");

        Group jackson = inventory.groups().stream()
                .filter(g -> g.definingClass().startsWith(JacksonAutoConfiguration.class.getName() + "$"))
                .findFirst().orElseThrow();
        assertThat(jackson.category()).isEqualTo(Category.AUTO_CONFIGURATION);

        Group banner = group(inventory, "com.anupam.autoconfig.banner.AuditBannerAutoConfiguration");
        assertThat(banner.category()).isEqualTo(Category.AUTO_CONFIGURATION);
        assertThat(banner.beanNames()).contains("auditBanner");
    }

    /** {@code /actuator/autoconfigaudit} serves the summary. */
    @Test
    void shouldServeAutoConfigAuditEndpoint() throws Exception {
        mockMvc.perform(get("/actuator/autoconfigaudit"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.positiveMatchCount").value(greaterThan(0)))
                .andExpect(jsonPath("$.negativeMatchCount").value(greaterThan(0)))
                .andExpect(jsonPath("$.positiveMatches").value(hasItem(MailSenderAutoConfiguration.class.getName())))
                .andExpect(jsonPath("$.exclusions").isArray());
    }

    /** {@code /actuator/beaninventory} serves totals and groups. */
    @Test
    void shouldServeBeanInventoryEndpoint() throws Exception {
        mockMvc.perform(get("/actuator/beaninventory"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totals.APPLICATION").value(greaterThan(0)))
                .andExpect(jsonPath("$.totals.AUTO_CONFIGURATION").value(greaterThan(0)))
                .andExpect(jsonPath("$.groups[?(@.definingClass=='com.anupam.autoconfig.product.ProductController')].category")
                        .value(hasItem("APPLICATION")));
    }

    /** The built-in conditions and beans endpoints are exposed as documented in the README. */
    @Test
    void shouldExposeBuiltInEndpoints() throws Exception {
        mockMvc.perform(get("/actuator/conditions")).andExpect(status().isOk())
                .andExpect(jsonPath("$.contexts").exists());
        mockMvc.perform(get("/actuator/beans")).andExpect(status().isOk())
                .andExpect(jsonPath("$.contexts").exists());
    }

    private static Group group(Inventory inventory, String definingClass) {
        return inventory.groups().stream()
                .filter(g -> g.definingClass().equals(definingClass))
                .findFirst().orElseThrow();
    }
}

package io.quarkusdroneshop.web;

import com.microsoft.playwright.*;
import com.microsoft.playwright.options.*;
import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import java.util.*;

public class WebTestQDCA105Pro3E2ETest {
  public static void main(String[] args) {
    try (Playwright playwright = Playwright.create()) {
      Browser browser = playwright.chromium().launch(new BrowserType.LaunchOptions()
        .setHeadless(true));
      BrowserContext context = browser.newContext();
      Page page = context.newPage();
      String appUrl = System.getProperty("app.url", "http://localhost:8080");
      page.navigate(appUrl + "/");
      page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName("ドローンを選ぶ")).first().click();
      // QD-A10 Pro シリーズのタブに切り替える (Pro の商品は、そのタブの中にあり、最初は、表示されていない)
      page.locator("a[data-target='#series-pro']").click();
      // Pro シリーズの 3 番目の「カートに追加」ボタン
      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("カートに追加")).nth(2).click();
      // Wait for modal to be visible before interacting
      page.locator("#myModal").waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE));
      page.locator("#item_form #name").fill("nmushino@redhat.com");
      // Click the Add submit button inside item_form to add item to order
      page.locator("#item_form button[type='submit']").click();
      page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("注文する")).click();
      page.close();
    }
  }
}
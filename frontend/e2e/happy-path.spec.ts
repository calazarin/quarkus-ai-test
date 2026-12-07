import { expect, test } from "@playwright/test";

// The Message ID the BFF returns is a UUID (spec S1).
const MESSAGE_ID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;

test("a submitted Message is accepted and shows its Message ID", async ({ page }) => {
  await page.goto("/");

  await page.getByLabel("Source").fill("(11) 99999-8888");
  await page.getByLabel("Destination").fill("(21) 98888-7777");
  await page.getByLabel("Original text").fill("Olá, tudo bem?");
  await page.getByRole("button", { name: "Submit" }).click();

  const accepted = page.getByRole("status");
  await expect(accepted).toContainText("Message accepted");
  await expect(accepted.locator("code")).toHaveText(MESSAGE_ID);

  // The form empties after an accepted Submission (S13).
  await expect(page.getByLabel("Original text")).toHaveValue("");
});

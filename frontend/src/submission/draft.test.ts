import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { checkDraft, readDraft, type Draft } from "./draft.ts";

const valid: Draft = {
  source: "(11) 99999-8888",
  destination: "21988887777",
  originalText: "Olá",
  translatedText: "",
};

describe("checkDraft: phone numbers (S2)", () => {
  for (const phone of [
    "(11) 99999-8888",
    "11 999998888",
    "+55 11 99999-8888",
    "5511999998888",
    "11.99999.8888",
    "55 99999 8888", // 55 is also a DDD
    "23 99999-8888", // unassigned DDD: left to the BFF
  ]) {
    it(`lets "${phone}" through`, () => {
      assert.deepEqual(checkDraft({ ...valid, source: phone }), {});
    });
  }

  for (const phone of [
    "",
    "   ",
    "(11) 3333-4444",
    "1199999888",
    "119999988888",
    "11 9999a-8888",
    "10 99999-8888",
    "+1 11 99999-8888",
  ]) {
    it(`flags "${phone}" on both number fields`, () => {
      const errors = checkDraft({ ...valid, source: phone, destination: phone });
      assert.deepEqual(Object.keys(errors), ["source", "destination"]);
    });
  }
});

describe("checkDraft: texts (S3)", () => {
  for (const blank of ["", "  \n\t ", "   "]) {
    it(`requires an Original text, given ${JSON.stringify(blank)}`, () => {
      assert.deepEqual(checkDraft({ ...valid, originalText: blank }), { originalText: "is required" });
    });

    it(`treats ${JSON.stringify(blank)} as an absent Translated text`, () => {
      assert.deepEqual(checkDraft({ ...valid, translatedText: blank }), {});
    });
  }

  for (const field of ["originalText", "translatedText"] as const) {
    it(`allows 1000 code points after trim in ${field}`, () => {
      assert.deepEqual(checkDraft({ ...valid, [field]: ` ${"😀".repeat(1000)} ` }), {});
    });

    it(`flags 1001 code points in ${field}`, () => {
      assert.deepEqual(checkDraft({ ...valid, [field]: "a".repeat(1001) }), {
        [field]: "must have at most 1000 characters",
      });
    });
  }
});

describe("checkDraft: trims exactly what the BFF trims (S3)", () => {
  it("does not call a lone U+FEFF blank", () => {
    assert.deepEqual(checkDraft({ ...valid, originalText: "﻿" }), {});
  });

  it("trims the control characters U+001C to U+001F", () => {
    assert.deepEqual(checkDraft({ ...valid, originalText: `${"a".repeat(1000)}\u001c\u001f` }), {});
  });
});

describe("readDraft", () => {
  it("reads the form fields as typed, without normalizing numbers", () => {
    const form = new FormData();
    for (const [name, value] of Object.entries(valid)) form.set(name, value);

    assert.deepEqual(readDraft(form), valid);
  });

  it("reads missing fields and files as empty", () => {
    const form = new FormData();
    form.set("source", new Blob(["x"]));

    assert.deepEqual(readDraft(form), { source: "", destination: "", originalText: "", translatedText: "" });
  });

  it("turns the CRLF line breaks of a posted form back into single characters", () => {
    const form = new FormData();
    form.set("originalText", "a\r\nb");

    assert.equal(readDraft(form).originalText, "a\nb");
  });
});

import { en } from './en.ts';

/** A new language is one more file of this shape, and no screen has to change for it. */
export type Texts = typeof en;

const languages: Record<string, Texts> = { en };

export const t: Texts =
	navigator.languages.map((tag) => languages[tag.split('-')[0]!]).find((texts) => texts) ?? en;

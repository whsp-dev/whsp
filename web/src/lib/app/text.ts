const segmenter = new Intl.Segmenter(undefined, { granularity: 'grapheme' });

/** [text] as the characters a person sees (an emoji with modifiers is one), which is what a length limit means to them. */
export function graphemes(text: string): string[] {
	return Array.from(segmenter.segment(text), (s) => s.segment);
}

/** What stands for a concealed value (a webhook URL's token): the same length whatever it hides. */
export const MASK = '••••••••••••••••••••';

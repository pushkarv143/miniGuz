/** Languages people are served in, as ISO 639-1 codes (what the API stores). */
export const LANGUAGES: [code: string, name: string][] = [
  ['en', 'English'], ['hi', 'Hindi (हिन्दी)'], ['bn', 'Bengali (বাংলা)'], ['mr', 'Marathi (मराठी)'],
  ['te', 'Telugu (తెలుగు)'], ['ta', 'Tamil (தமிழ்)'], ['gu', 'Gujarati (ગુજરાતી)'], ['ur', 'Urdu (اردو)'],
  ['kn', 'Kannada (ಕನ್ನಡ)'], ['or', 'Odia (ଓଡ଼ିଆ)'], ['ml', 'Malayalam (മലയാളം)'], ['pa', 'Punjabi (ਪੰਜਾਬੀ)'],
  ['as', 'Assamese (অসমীয়া)'],
];

/** Options for a language select; keeps an unlisted saved code selectable. */
export function LanguageOptions({ current, empty }: { current?: string; empty?: string }) {
  return (
    <>
      {empty !== undefined && <option value="">{empty}</option>}
      {current && !LANGUAGES.some(([code]) => code === current) && <option value={current}>{current}</option>}
      {LANGUAGES.map(([code, name]) => <option key={code} value={code}>{name}</option>)}
    </>
  );
}

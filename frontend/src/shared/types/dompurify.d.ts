declare module "dompurify" {
  type SanitizeConfig = {
    ADD_ATTR?: string[] | undefined;
    ADD_TAGS?: string[] | undefined;
    ALLOWED_ATTR?: string[] | undefined;
    ALLOWED_TAGS?: string[] | undefined;
    FORBID_ATTR?: string[] | undefined;
    FORBID_TAGS?: string[] | undefined;
    RETURN_DOM?: false | undefined;
    [key: string]: unknown;
  };

  type DOMPurifyModule = {
    sanitize: {
      (source: string, config: SanitizeConfig & { RETURN_DOM_FRAGMENT: true }): DocumentFragment;
      (source: string, config?: SanitizeConfig): string;
    } | undefined;
  };

  const DOMPurify: DOMPurifyModule;
  export default DOMPurify;
}

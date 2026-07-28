import { useNewArticlePageRuntimeCommands, type RuntimeCommandOptions } from "./useNewArticlePageRuntimeCommands";

export type NewArticlePageLifecycleCommands = ReturnType<typeof useNewArticlePageRuntimeCommands>;

type PageLifecycleBridgeOptions = RuntimeCommandOptions & {
  lateBoundRuntime: {
    pageCommands: NewArticlePageLifecycleCommands | null;
  };
};

export function useNewArticlePageLifecycleBridge(options: PageLifecycleBridgeOptions) {
  const { lateBoundRuntime, ...runtimeCommandOptions } = options;
  const pageCommands = useNewArticlePageRuntimeCommands(runtimeCommandOptions);

  lateBoundRuntime.pageCommands = pageCommands;

  return pageCommands;
}

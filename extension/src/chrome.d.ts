export {};

declare global {
  namespace chrome {
    namespace tabs {
      interface Tab {
        id?: number;
        windowId?: number;
        url?: string;
        active?: boolean;
      }

      interface QueryInfo {
        active?: boolean;
        currentWindow?: boolean;
        url?: string | string[];
      }

      function query(queryInfo: QueryInfo): Promise<Tab[]>;
      function sendMessage<T = unknown>(tabId: number, message: unknown): Promise<T>;
      function update(tabId: number, updateProperties: { active?: boolean; url?: string }): Promise<Tab>;
      function create(createProperties: { url: string; active?: boolean }): Promise<Tab>;
    }

    namespace windows {
      function update(windowId: number, updateInfo: { focused?: boolean }): Promise<unknown>;
    }

    namespace scripting {
      interface InjectionTarget {
        tabId: number;
      }

      function executeScript<TArgs extends unknown[]>(injection: {
        target: InjectionTarget;
        files?: string[];
        func?: (...args: TArgs) => void;
        args?: TArgs;
      }): Promise<unknown[]>;
    }

    namespace storage {
      interface StorageArea {
        get(keys?: string | string[]): Promise<Record<string, unknown>>;
        set(items: Record<string, unknown>): Promise<void>;
      }
      const local: StorageArea;
    }

    namespace permissions {
      interface Permissions {
        origins?: string[];
        permissions?: string[];
      }

      function contains(permissions: Permissions): Promise<boolean>;
      function request(permissions: Permissions): Promise<boolean>;
    }

    namespace runtime {
      interface MessageSender {
        tab?: tabs.Tab;
      }

      const onMessage: {
        addListener(
          callback: (
            message: unknown,
            sender: MessageSender,
            sendResponse: (response?: unknown) => void,
          ) => boolean | void,
        ): void;
      };
    }
  }
}

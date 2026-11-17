declare namespace chrome {
  namespace runtime {
    interface MessageSender {
      tab?: chrome.tabs.Tab;
      frameId?: number;
      id?: string;
      url?: string;
    }

    interface LastError {
      message?: string;
    }

    const lastError: LastError | undefined;

    function getURL(path: string): string;
    function openOptionsPage(): Promise<void>;
    function sendMessage<TMessage = unknown, TResponse = unknown>(
      message: TMessage,
    ): Promise<TResponse>;

    const onMessage: {
      addListener(
        callback: (
          message: unknown,
          sender: MessageSender,
          sendResponse: (response?: unknown) => void,
        ) => boolean | undefined,
      ): void;
    };

    const onInstalled: {
      addListener(callback: (details: { reason: string }) => void): void;
    };
  }

  namespace storage {
    interface StorageArea {
      get<T extends Record<string, unknown>>(keys?: string | string[] | null): Promise<T>;
      set(items: Record<string, unknown>): Promise<void>;
      remove(keys: string | string[]): Promise<void>;
    }

    const local: StorageArea;
  }

  namespace tabs {
    interface Tab {
      id?: number;
      url?: string;
      title?: string;
      active?: boolean;
      incognito: boolean;
      windowId?: number;
    }

    function query(queryInfo: { active?: boolean; currentWindow?: boolean }): Promise<Tab[]>;
    function update(tabId: number, updateProperties: { url?: string }): Promise<Tab>;
  }

  namespace extension {
    const inIncognitoContext: boolean;
    function isAllowedIncognitoAccess(): Promise<boolean>;
  }

  namespace declarativeNetRequest {
    type RuleActionType = 'block' | 'redirect' | 'allow';
    type ResourceType = 'main_frame' | 'sub_frame' | 'xmlhttprequest' | 'image' | 'script';

    interface RuleCondition {
      urlFilter?: string;
      resourceTypes?: ResourceType[];
    }

    interface RuleAction {
      type: RuleActionType;
      redirect?: {
        extensionPath?: string;
      };
    }

    interface Rule {
      id: number;
      priority?: number;
      action: RuleAction;
      condition: RuleCondition;
    }

    function getDynamicRules(): Promise<Rule[]>;
    function updateDynamicRules(options: {
      removeRuleIds?: number[];
      addRules?: Rule[];
    }): Promise<void>;
  }
}

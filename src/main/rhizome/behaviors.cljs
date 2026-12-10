(ns rhizome.behaviors
  (:require [rhizome.directive :refer [execute]]
            rhizome.directive.dom
            rhizome.directive.http
            [rhizome.dom :as dom]
            [rhizome.expr :as expr]
            [rhizome.signals :as signals])
  (:refer-clojure :exclude [drop]))

(defonce registry
  (atom {}))

(defn register! [config]
  (swap! registry assoc
    (:attribute config)
    config))

(def bind
  "Two-way: the control seeds the signal, then each follows the other."
  {:attribute     :rhizome.core/bind
   :on-mount      (fn [binding el]
                    (let [[signal-name signal-init] binding]
                      (signals/listen! signal-name
                                       (fn [new-value]
                                         (dom/set-bound-value! el new-value)))
                      (signals/put! signal-name signal-init)))
   :default-event :event/input
   :listener      (fn [_e binding el]
                    (let [[signal-name] binding]
                      (signals/put! signal-name (dom/bound-value el))))})

(def text
  {:attribute :rhizome.core/text
   :on-mount  (fn [expr el]
                (expr/watch! expr
                             (fn [new-value]
                               (set! (.-textContent el) (str new-value)))))})

(def class
  "Adds `:class` while `:pred` evaluates truthy, removes it otherwise."
  {:attribute :rhizome.core/class
   :on-mount  (fn [binding el]
                (let [{:keys [pred class]} binding]
                  (expr/watch! pred
                               (fn [new-value]
                                 (if new-value
                                   (.add (.-classList el) class)
                                   (.remove (.-classList el) class))))))})

(def show
  "Hides the element while its expression is falsey.

  Clearing `display` hands the element back to the stylesheet rather than
  forcing a value the sheet did not ask for."
  {:attribute :rhizome.core/show
   :on-mount  (fn [expr el]
                (expr/watch! expr
                             (fn [new-value]
                               (set! (.. el -style -display)
                                     (if new-value
                                       ""
                                       "none")))))})

(def debug
  "Development aid: prints the whole signal registry into the element."
  {:attribute :rhizome.core/debug
   :on-mount  (fn [_ el]
                (let [render! (fn [entries]
                                (set! (.-textContent el)
                                      (pr-str (update-vals entries :value))))]
                  (render! @signals/registry)
                  (cljs.pprint/pprint @signals/registry)
                  (add-watch signals/registry
                             el
                             (fn [_ _ _ entries] (render! entries)))))})

(def click
  {:attribute     :rhizome.core/on-click
   :default-event :event/click
   :listener      (fn [e directive el]
                    (execute (assoc directive
                               :event e
                               :el    el)))})

(def submit
  {:attribute     :rhizome.core/submit
   :default-event :event/submit
   :listener      (fn [e directive el]
                    (execute (assoc directive
                               :event e
                               :el    el)))})

(def input
  {:attribute     :rhizome.core/input
   :default-event :event/input
   :listener      (fn [e directive el]
                    (execute (assoc directive
                               :event e
                               :el    el)))})

(def drop
  {:attribute     :rhizome.core/on-drop
   :default-event :event/drop
   :listener      (fn [e directive el]
                    (execute (assoc directive
                               :event e
                               :el    el)))})

(def dragover
  {:attribute     :rhizome.core/dragover
   :default-event :event/dragover
   :listener      (fn [e directive el]
                    (execute (assoc directive
                               :event e
                               :el    el)))})

(def load
  "Runs its directive as soon as the element mounts, with no event to wait on.

  The response is expected to drop the attribute, or the new element mounts and
  fetches again."
  {:attribute :rhizome.core/on-load
   :on-mount  (fn [directive el] (execute (assoc directive :el el)))})

(ns rhizome.directive.dom
  (:require ["idiomorph" :refer [Idiomorph]]
            [rhizome.directive :refer [execute]]
            [rhizome.dom :as dom]))

(defn- parse-fragment
  "Parses an HTML string into a seq of its top-level elements.

  `template` is the only parse context that accepts any content, so bare
  `<tr>` and `<td>` survive."
  [html]
  (let [tpl (js/document.createElement "template")]
    (set! (.-innerHTML tpl) html)
    (array-seq (.. tpl -content -children))))

(defn morph-target
  "Find the element a morph directive replaces.

   An element with no id, or an id that is not on the page, matches nothing."
  [element]
  (some-> (not-empty (.-id element))
          js/document.getElementById))

(defmethod execute :dom/navigate
  [{:keys [dom/url]}]
  (dom/visit! url))

(defmethod execute :dom/remove
  [{:keys [dom/id]}]
  (some-> (js/document.getElementById id)
          .remove))

(defmethod execute :prevent-default
  [{:keys [event]}]
  (.preventDefault event))

(defmethod execute :dom/morph
  [{:keys [dom/content]}]
  (doseq [element (parse-fragment content)]
    (if-let [target (morph-target element)]
      (.morph Idiomorph target element #js {:morphStyle "outerHTML"})
      (js/console.warn
        "rhizome: dropped a response element, no element on the page has id"
        (pr-str (.-id element))
        element))))

(defmethod execute :dom/add-class
  [{:dom/keys [target-id classname]}]
  (let [el (js/document.getElementById target-id)]
    (dom/add-class el classname)))

(defmethod execute :dom/remove-class
  [{:dom/keys [target-id classname]}]
  (let [el (js/document.getElementById target-id)]
    (dom/remove-class el classname)))

;; TODO: change container-id to target-id
(defmethod execute :dom/append
  [{:dom/keys [content container-id]}]
  (doseq [element (parse-fragment content)]
    (if-let [target (js/document.getElementById container-id)]
      (.appendChild target element)
      (js/console.warn
        "rhizome: dropped a response element, no element on the page has id"
        (pr-str container-id)
        element))))


